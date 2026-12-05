# Apex Browser

Apex Browser is an independent, native Android browser built with Kotlin, AndroidX, and the system WebView. It is made for people who want a clean, fast browser without an account, a subscription, or a remote sync service.

The app is a standard Android Studio project. All release builds are produced by GitHub Actions, and the release APK is signed so it can be installed directly on a phone.

## Features

- **Tabs and private tabs** — open several pages, switch between them, and keep private tabs out of local history.
- **Instant search** — type a URL or a search query in the same address bar. Google, DuckDuckGo, Bing, and Brave Search are supported.
- **Local start page** — a fast, offline home screen with shortcuts and quick access to browser pages.
- **Ad and tracker blocking** — a bundled host blocklist removes common advertising and tracking requests. It can be turned off in Settings.
- **History and bookmarks** — stored only on the device and easy to clear.
- **Downloads** — files are handed to Android's DownloadManager, with a built-in downloads list.
- **Reader mode** — extracts the main article from a page and displays it in a calm, adjustable reading view.
- **Find in page** — search text on the current page with match counts.
- **Desktop site** — request the desktop version of a page when a mobile layout is too limited.
- **Dark mode** — follow the system, or choose light or dark mode.
- **Privacy controls** — JavaScript, image loading, history, and ad blocking can each be controlled independently.

## Requirements

- Android 8.0 (API 26) or newer.
- A device with an up-to-date Android System WebView.

## Install

1. Open the **Actions** tab on GitHub and choose the latest successful **Android CI** run.
2. Download the `apex-browser-apk` artifact, or download `apex-browser.apk` from a tagged **Releases** entry.
3. Allow installation from your browser or file manager when Android asks.
4. Open the APK and install it.

The build produces one universal APK because Apex Browser has no ABI-specific native libraries. The same APK works on 32-bit and 64-bit phones. A signed Android App Bundle is also published for stores that accept AAB uploads.

## Build locally

Open the project folder in Android Studio, or use a terminal with JDK 21:

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`.

For a signed release build, copy `key.properties.example` to `key.properties`, point `storeFile` at your keystore, and fill in the passwords. The release build also accepts `APEX_KEYSTORE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` environment variables.

```bash
./gradlew assembleRelease bundleRelease
```

## Continuous integration

The workflow in `.github/workflows/build.yml`:

- runs lint and builds a debug APK on every push and pull request;
- decodes the release keystore from repository secrets on trusted branches;
- builds and signs the release APK and AAB;
- uploads the installable APK, the AAB, checksums, and an install note;
- attaches the same files to a GitHub Release when a `v*` tag is pushed.

Required repository secrets:

| Secret | Purpose |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias inside the keystore |
| `KEY_PASSWORD` | Key password |

## Privacy

Apex Browser has no account system, no analytics SDK, no advertising SDK, and no remote sync. Tabs, history, bookmarks, and settings are stored in the app's private data directory on the device. The browser engine is the Android System WebView supplied by the device.

Private tabs are excluded from local history and load with caching disabled. Android WebView maintains one cookie store for the app, so cookies can be shared between normal and private tabs. Use **Settings → Clear browsing data** to remove cookies and site storage.

Web pages are controlled by the sites you visit. Apex Browser can block known ad and tracker hosts and can disable JavaScript or images, but it does not modify page content beyond that.

## License

Apache License 2.0. See [LICENSE](LICENSE).
