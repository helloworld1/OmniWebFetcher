# OmniWebFetcher

![OmniWebFetcher Feature Graphic](arts/feature_graphic.png)

<p>
  <a href="https://github.com/helloworld1/OmniWebFetcher/releases"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="80"></a>
</p>

**OmniWebFetcher** (`org.liberty.android.owf`) is an Android app for browsing, previewing, and downloading the assets behind any web page—favicons, images, videos, audio files, JavaScript files, and HTML documents—from a single clean interface.

---

## Screenshots

| Home | Resource List | Image Preview | Code Preview |
| :---: | :---: | :---: | :---: |
| <img src="arts/screenshot_home.png" width="210" alt="Home screen" /> | <img src="arts/screenshot_results.png" width="210" alt="Fetched resource list and filters" /> | <img src="arts/screenshot_image_preview.png" width="210" alt="Zoomable image preview" /> | <img src="arts/screenshot_code_preview.png" width="210" alt="Syntax-highlighted code preview" /> |

---

## How to Use

1. **Enter a web address** (e.g., `example.com` or `https://example.com`) or pick a previously visited site from **Recent**.
2. *(Optional)* Turn on **Render JS (SPA)** if the page loads images, videos, or scripts dynamically via JavaScript. While capturing, you can tap **Finish Capture** anytime to stop waiting and view results right away.
3. Tap **Fetch** to inspect the page.
4. **Filter & search** results using the category chips (`All`, `Favicon`, `Image`, `Video`, `Audio`, `JavaScript`, `HTML`), the search bar, or the sort menu (`Default`, `Type`, `Name`, `Size`).
5. **Tap any item** (or its eye icon) to preview it right inside the app.
6. **Download** what you need:
   - Tap an item's **Download** button to choose where to save that file.
   - Tap **Save All** to save all currently filtered (or checked) items into a folder you choose.
   - Tap **ZIP** to bundle everything into a single `.zip` archive organized by file type.

---

## Features

### Web Asset Discovery
- **Fast Static Fetch (Default):** Quickly reads a page's HTML, linked/inline CSS, and web app manifest without running scripts.
- **Render JS (SPA) Mode:** Loads the page in an offscreen browser session to capture assets added dynamically by JavaScript, computed CSS background images, and authenticated/session media.

| Filter | What Gets Found |
|---|---|
| **Favicon** | Site icons, Apple Touch icons, web app manifest icons, and `/favicon.ico` |
| **Image** | Page images (`<img>`, `srcset`, lazy-loaded attributes, `<picture>`), video posters, social preview cards, inline `<svg>` graphics, embedded `data:image/*` images, and CSS background images |
| **Video** | HTML `<video>` / `<source>` files, video links (`.mp4`, `.webm`, `.mov`, `.m4v`, `.ogv`), social video tags, and adaptive streams (`.m3u8`, `.mpd`) |
| **Audio** | HTML `<audio>` / `<source>` files, audio links (`.mp3`, `.m4a`, `.aac`, `.ogg`, `.opus`, `.wav`, `.flac`, `.weba`, `.mid`), social audio tags (`og:audio`), preloaded audio, and embedded `data:audio/*` URIs |
| **JavaScript** | External `.js` scripts, preloaded module scripts, and inline `<script>` blocks |
| **HTML** | The main page HTML, embedded `<iframe>` / `<frame>` pages, and inline `srcdoc` frames |

### Filtering & Organization
- Multi-select filter chips with live item counts per category.
- Instant keyword search across filename, URL, MIME type, and resource category.
- Long-press any row (or tap the multi-select icon) to check specific items before batch exporting.
- Automatic history of recently fetched URLs and remembered **Render JS** preference.

### Built-in Previews
- **Images & Favicons:** Thumbnail previews and a full-screen viewer with pinch-to-zoom, pan, double-tap zoom reset, and a checkerboard backdrop for transparent PNGs, SVGs, GIFs, and `.ico` icons.
- **Videos & Streams:** Built-in video player supporting standard video files (`.mp4`, `.webm`) as well as HLS (`.m3u8`) and DASH (`.mpd`) streams.
- **Audio Player:** Built-in audio player supporting `.mp3`, `.m4a`, `.aac`, `.ogg`, `.opus`, `.wav`, `.flac`, embedded `data:audio/*` URIs, and streams with seek scrubbing, ±10s skip, and mute controls.
- **JavaScript & HTML:** Monospace code viewer with line numbers, syntax highlighting, word-wrap toggle, find-in-code search, and one-tap copy.

### Flexible Downloads
- **No Storage Permissions Required:** Uses the Android system file and folder picker so you stay in full control of where files are saved.
- **Single File Download:** Saves any item with a suggested filename and file type.
- **Save All to Folder:** Downloads multiple items in parallel into any chosen folder, automatically resolving duplicate filenames.
- **Export as ZIP:** Packages items into `favicon/`, `image/`, `video/`, `audio/`, `javascript/`, and `html/` folders inside a `.zip` file, along with a `manifest.txt` listing every source URL and any items that failed to download.

---

## Building from Source

Requires Android 8.0 (API 26) or newer to install. Build or test from the repository root using the Gradle wrapper:

```bash
# Build the debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```

The generated APK will be at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Permissions

Declared in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml):
- **Internet** (`android.permission.INTERNET`) — Fetch web pages, assets, and media previews.
- **Network State** (`android.permission.ACCESS_NETWORK_STATE`) — Check network connectivity.

---

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
