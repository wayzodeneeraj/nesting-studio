# GeoProof Pro – Camera, Scanner & Frames

<img src="docs/images/ic_launcher_512.png" width="96" align="right" alt="GeoProof Pro icon"/>

A native Android app (Kotlin, Jetpack Compose, Material 3) that combines:

1. **Camera** – normal, GPS-stamped and live-frame photography with EXIF geotagging you control.
2. **Document scanner** – edge detection, perspective correction, filters, multipage documents,
   on-device OCR (Latin + Devanagari) and searchable / password-protected PDFs.
3. **Frames & branding** – 25 original frames, your own PNG/WebP/JPG/SVG frames, a layered frame
   editor, reusable templates and batch processing with ZIP export.

Everything runs offline on the phone. No account, no ads, no analytics, no Claude dependency.

| Home | GPS stamp editor | Frames | Frame editor |
|---|---|---|---|
| <img src="docs/images/01_home.png" width="200"/> | <img src="docs/images/04_stamp_editor.png" width="200"/> | <img src="docs/images/06_frames_library.png" width="200"/> | <img src="docs/images/07_frame_editor.png" width="200"/> |

| Gallery | Settings | Dark theme | Permission handling |
|---|---|---|---|
| <img src="docs/images/08_gallery.png" width="200"/> | <img src="docs/images/09_settings.png" width="200"/> | <img src="docs/images/02_home_dark.png" width="200"/> | <img src="docs/images/03_camera_permission_denied.png" width="200"/> |

*Screenshots are rendered from the real Compose screens by the Robolectric UI tests
(`UiScreensTest`), not mock-ups. The camera preview itself cannot be rendered without a device.*

## Quick start

* **Install on a phone (side-load):** use `app-arm64-v8a-preview.apk` (most phones from 2017 on) or
  `app-universal-preview.apk`. See [docs/BUILD_AND_INSTALL.md](docs/BUILD_AND_INSTALL.md).
* **Build:** `./gradlew assembleDebug` (JDK 17+, Android SDK 36). Details in the same document.
* **Test:** `./gradlew testDebugUnitTest` – 101 JVM / Robolectric tests.

## Requirements

* Android 10 (API 29) or newer; targets Android 16 (API 36).
* Camera recommended (import works without one). GPS for geotagging.

## Documentation

| Document | Contents |
|---|---|
| [BUILD_AND_INSTALL.md](docs/BUILD_AND_INSTALL.md) | Installation, build variants, signing, App Bundle, CI |
| [USER_MANUAL.md](docs/USER_MANUAL.md) | How to use every feature |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules, data flow, key design decisions |
| [DATABASE_SCHEMA.md](docs/DATABASE_SCHEMA.md) | Room schema (v1) and settings model |
| [FEATURE_MATRIX.md](docs/FEATURE_MATRIX.md) | Every requirement with its implementation / test status |
| [TEST_REPORT.md](docs/TEST_REPORT.md) | What was tested, how, and results |
| [KNOWN_LIMITATIONS.md](docs/KNOWN_LIMITATIONS.md) | Honest list of gaps and untested areas |
| [PRIVACY.md](docs/PRIVACY.md) | Privacy policy draft and Play "Data safety" notes |
| [THIRD_PARTY_LICENSES.md](docs/THIRD_PARTY_LICENSES.md) | Libraries and licences |

## Project layout

```
geoproof-pro/
├── app/src/main/java/com/geoproof/pro/
│   ├── core/          formatting, file naming, JSON
│   ├── data/          Room DB, DataStore settings, media library, capture processing
│   ├── location/      GPS tracker, geocoder, compass, opt-in map tiles
│   ├── stamp/         GPS stamp model + renderer (8 styles)
│   ├── imaging/       bitmap I/O, EXIF write/strip
│   ├── scanner/       pure-Kotlin edge detection, perspective, filters, deskew
│   ├── ocr/           ML Kit on-device OCR wrapper
│   ├── pdf/           PDF builder (text layer, AES-256) and PDF tools
│   ├── frames/        built-in frames, painters, compositor, custom frames
│   ├── batch/ backup/ batch processing, ZIP, local backup/restore
│   └── ui/            Compose screens (home, camera, scanner, frames, gallery, projects, settings, pdf)
├── app/src/test/      unit + Robolectric tests
├── app/schemas/       exported Room schema
├── keystore/          project DEBUG keystore only (never for Play releases)
├── tools/             OCR text-layer font generator
└── docs/
```
