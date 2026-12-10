# OmniWebFetcher

**Application ID:** `org.liberty.android.owf`

**OmniWebFetcher** is a native Android app built with Kotlin, Jetpack Compose, and Material 3 for inspecting, filtering, previewing, and downloading web page assets directly from any `http://` or `https://` URL.

---

## Features

### Hybrid Resource Discovery
- **Fast Static Parser (Default):** Fetches the target URL with OkHttp and parses HTML, `<base href>`, CSS rules, and Web App Manifests with Jsoup.
- **Optional "Render JS (SPA)" Capture:** Runs an offscreen sandboxed `WebView` to intercept dynamically loaded network requests, evaluate live DOM elements, extract computed `background-image` URLs, and share session cookies with image/video/download requests—complete with a **Finish Capture** button to complete early.

### Supported Resource Categories
| Filter | Extracted Sources |
|---|---|
| **Favicon** | `<link rel="icon" / "shortcut icon" / "apple-touch-icon" / "mask-icon">`, `<link rel="manifest">` icons, and verified `/favicon.ico` fallback |
| **Image** | `<img src / data-src / data-original / srcset>`, `<picture><source srcset>`, `<video poster>`, OpenGraph/Twitter meta images, inline `<svg>`, `data:image/*` URIs, and CSS `url(...)` assets |
| **Video** | `<video src>`, `<video><source src>`, OpenGraph/Twitter video meta tags, video file links (`.mp4`, `.webm`, `.mov`, `.m4v`, `.ogv`), and adaptive streams (`.m3u8`, `.mpd`) |
| **JavaScript** | External `<script src>`, `<link rel="modulepreload" / preload as="script">`, and executable inline `<script>` blocks |
| **HTML** | Main fetched HTML document, `<iframe src>`, `<frame src>`, and inline `<iframe srcdoc>` |

### Filtering, Search & History
- Multi-select filter chips (`All`, `Favicon`, `Image`, `Video`, `JavaScript`, `HTML`) with live per-category counts.
- Real-time keyword search across filename, URL, MIME type, and category.
- Sorting by `Default`, `Type`, `Name`, or `Size`.
- Checkbox multi-select mode (via toolbar toggle or long-press) to export either all filtered items or a selected subset.
- Recent URL history and `Render JS` toggle state persisted locally via DataStore Preferences.

### Previews
- **Images & Favicons:** Thumbnails and full-screen pinch-to-zoom/pan viewer over a checkerboard transparency backdrop, powered by Coil 3 with SVG, animated GIF/WebP, and a custom `.ico` decoder (`IcoDecoder`).
- **Videos & Streams:** Embedded Media3 ExoPlayer preview supporting MP4, WebM, HLS (`.m3u8`), and DASH (`.mpd`) with `Referer` and cookie forwarding.
- **JavaScript & HTML:** Line-numbered monospace code viewer with syntax highlighting, word-wrap toggle, find-in-code search, copy, and download (display capped at 512 KB for smooth scrolling while downloads always save the full file).

### Downloads via Storage Access Framework (SAF)
All exports use Android's Storage Access Framework so **no storage permissions are required**:
- **Single Item:** Opens the system `ACTION_CREATE_DOCUMENT` picker pre-filled with a sanitized filename and dynamic per-item MIME type.
- **Save All to Folder:** Opens `OpenDocumentTree` and writes deduplicated files concurrently via `DocumentFile`.
- **Download All as ZIP:** Opens `ACTION_CREATE_DOCUMENT` (`application/zip`) and streams assets into category folders (`favicon/`, `image/`, `video/`, `javascript/`, `html/`) alongside a `manifest.txt` summary listing exported files and any failed/skipped items.

---

## Tech Stack & Requirements

- **Android SDK:** `minSdk = 26` (Android 8.0), `targetSdk = 37`, `compileSdk = 37.2`
- **Build System:** Gradle `9.9.4`, Android Gradle Plugin `9.5.3` (built-in Kotlin), Kotlin `2.5.0`, JDK `17+` (verified on JDK 21)
- **SDK Components Required:** `platforms;android-37.2` and `build-tools;36.0.0`
- **UI:** Jetpack Compose BOM `2026.12.00` (Compose `1.13.1`, Material 3 `1.5.0`, `material-icons-extended`)
- **Libraries:**
  - OkHttp `5.5.1` (`mockwebserver3` `5.5.1` for tests)
  - Jsoup `1.24.1`
  - Coil 3 `3.7.0` (`coil-compose`, `coil-network-okhttp`, `coil-svg`, `coil-gif`, `coil-video`)
  - AndroidX Media3 `1.11.1` (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-exoplayer-dash`, `media3-ui`)
  - AndroidX `core-ktx` `1.19.1`, `activity-compose` `1.13.0`, `lifecycle-*` `2.11.1`, `documentfile` `1.1.0`, `datastore-preferences` `1.3.0`
  - Kotlinx Coroutines `1.11.0`

---

## Project Structure

```text
app/src/
├── main/java/org/liberty/android/owf/
│   ├── OmniWebFetcherApp.kt        # Coil 3 SingletonImageLoader configuration
│   ├── MainActivity.kt             # Edge-to-edge Compose entry point
│   ├── domain/
│   │   ├── model/                  # ResourceType, WebResource, FilterState, FetchResult, ExportProgress
│   │   └── util/                   # UrlNormalizer, FilenameSanitizer, ResourceFilterEngine, DataUriParser
│   ├── data/
│   │   ├── network/                # HttpClientProvider, OkHttpResourceFetcher, WebViewCookieJar
│   │   ├── parser/                 # StaticHtmlExtractor, CssUrlExtractor, WebManifestParser, ResourceMerger, WebViewCaptureEngine
│   │   ├── image/                  # IcoParser & Coil 3 IcoDecoder
│   │   ├── export/                 # SafExportManager & ZipExportWriter
│   │   ├── prefs/                  # RecentUrlStore (DataStore)
│   │   └── repository/             # WebFetchRepository
│   └── ui/
│       ├── theme/                  # Material 3 colors, typography, and theme
│       ├── components/             # UrlInputSection, FilterAndSearchBar, ResourceListItem, ExportBottomBar, ExportProgressDialog
│       ├── preview/                # ImagePreviewDialog, VideoPreviewDialog, CodePreviewDialog
│       ├── MainScreen.kt           # Main scaffold & SAF ActivityResult launchers
│       └── MainViewModel.kt        # StateFlow state holder & export/fetch orchestration
└── test/java/org/liberty/android/owf/
    ├── domain/util/                # Unit tests for URL, filename, filter, and data URI utilities
    └── data/                       # Unit tests for IcoDecoder, StaticHtmlExtractor, and ZipExporter
```

---

## Building & Testing

Run from the repository root using the included Gradle wrapper:

```bash
# Run JVM unit tests
./gradlew testDebugUnitTest

# Build the debug APK
./gradlew assembleDebug

# Run Android Lint
./gradlew lintDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Permissions

Declared in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml):
- `android.permission.INTERNET` — Fetch web pages, assets, and media previews.
- `android.permission.ACCESS_NETWORK_STATE` — Network state checks.

---

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
