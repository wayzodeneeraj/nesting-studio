# Feature completion matrix

Status legend (as requested):

* **✅ Implemented and tested** – code complete and verified by automated tests that ran successfully
  (JVM unit tests or Robolectric tests with real Android graphics; see [TEST_REPORT.md](TEST_REPORT.md)).
* **🟡 Implemented but not tested** – code complete and compiles; not verified by an automated test,
  usually because it needs camera hardware, sensors, network or a human tapping through the UI.
* **🟠 Partially implemented** – works with stated gaps.
* **❌ Not implemented**
* **⛔ Blocked by environment limitations** – could not be done or verified in this environment.

No emulator was available. **Physical-device smoke test (manual, by the owner, 2026-11-29):** app
start / home, Normal camera capture, GPS camera with stamp, scanner capture → PDF export, and
applying a frame were all reported working on the owner's phone (see TEST_REPORT.md). Rows below
marked 🟡 that are not part of that smoke test remain unverified on a device; "tested" in this
table means automated tests.

## Platform & home

| Feature | Status | Evidence / notes |
|---|---|---|
| Kotlin, Compose, Material 3, MVVM, CameraX, Room, MediaStore, SAF | ✅ | builds; DB and storage covered by tests |
| Android 10+ (minSdk 29), targets API 36 | ✅ | verified with `aapt2 dump badging` |
| Works without Claude / account / API key | ✅ | no network services required; no account code |
| Home with Camera, Scanner, Frames, Gallery | ✅ | `UiScreensTest.homeShowsFourPrimaryDestinationsAndModes` |
| Access to Projects, Settings, Templates, Help & permissions | ✅ | same test (render); navigation taps not tested |
| Capture immediately, no registration/project | ✅ | by design; capture pipeline tested without project |
| Light & dark theme | ✅ | `homeDarkTheme` screenshot |
| Original app icon, splash screen | ✅ | `IconExportTest`; splash via core-splashscreen (🟡 visual on device) |
| Accessibility | 🟠 | content descriptions on icon buttons, Material components, large targets; no TalkBack audit |
| UI language setting | 🟠 | English UI only; Android per-app language entry exists. Hindi/Marathi **UI** translations not done |

## Module A – Camera

| Feature | Status | Evidence / notes |
|---|---|---|
| Normal / GPS / Frame modes and switching | 🟡 | UI + CameraX binding need a device; post-processing per mode ✅ `CaptureProcessorTest` |
| Front/rear switch, flash (off/auto/on/torch) | 🟡 | device needed |
| Tap-to-focus, pinch-to-zoom, exposure compensation | 🟡 | device needed |
| Grid lines, timer (0/3/5/10 s) | 🟡 | device needed |
| Portrait & landscape | 🟡 | activity rotates; layouts for both; device needed |
| Resolution & JPEG quality selection | 🟡 | CameraX `ResolutionSelector`; device needed |
| Shutter sound (respects mandatory regions) | 🟡 | `MediaActionSound.mustPlayShutterSound()` |
| Import photos from gallery | 🟡 | photo picker; import into library ✅ (`MediaLibrary.importImage` used by tests indirectly) |
| GPS fields: lat, long, accuracy, altitude, date, time, project, org, remarks, logo | ✅ | `StampRendererTest` |
| Address, city, state, country, postal code | 🟠 | rendering ✅; obtaining them uses the platform Geocoder (opt-in, online) — 🟡 not testable here |
| Compass direction | 🟡 | rotation-vector sensor + true-north declination; device needed |
| Enable/disable every field | ✅ | `StampRendererTest` (fields drive lines) |
| Decimal and DMS coordinates | ✅ | `FormattersTest` |
| Geotag options: stamp / EXIF / both / neither | ✅ | `CaptureProcessorTest` (all four combinations) |
| No GPS metadata when geotagging disabled | ✅ | `CaptureProcessorTest`, `ExifToolsTest` |
| Never fabricate coordinates | ✅ | stamp/no-fix, capture/no-fix, `FieldResolver` tests |
| GPS status & accuracy before capture | 🟠 | tracker states ✅ `LocationTest`; on-screen chip/sheet 🟡 |
| Capture without geotag or wait for fix | 🟡 | explicit dialog (wait / without location / last reported fix) |
| GPS-derived vs manual values distinguished | ✅ | provider label on stamp, `fromGps` flags, metadata sheet sections |
| Mock-location warning | ✅ | `StampRendererTest.mockLocationIsFlagged` |
| 8 stamp designs | ✅ | all styles × positions × orientations render inside image |
| Font, size, colours, opacity, position, logo position, size, formats | ✅ | renderer tested; editor screen render ✅ |
| Live preview before capture | ✅ | preview/output proportionality test; live camera overlay 🟡 |
| Reusable stamp templates | 🟡 | save/load UI; persistence covered by backup test |
| Map thumbnail on photo (OpenStreetMap, opt-in) | 🟡 | needs network; offline shows "Map unavailable" (rendered in tests) |
| Location map preview (interactive map) | 🟠 | only the thumbnail on the stamp/preview; no interactive map view |
| Open location in a map app | 🟡 | `geo:` intent from the viewer |

## Module B – Document scanner

| Feature | Status | Evidence / notes |
|---|---|---|
| 11 scanning modes | 🟠 | modes set default filter and fixed aspect (ID/business card ✅ tested); no mode-specific detection tuning |
| Automatic edge detection | ✅ | `EdgeDetectorTest` (6), `ScanAndroidTest` (synthetic photos); real-world accuracy 🟡 |
| Live edge overlay & auto-capture | 🟡 | CameraX ImageAnalysis; device needed |
| Manual four-corner adjustment with magnifier | 🟡 | UI |
| Perspective correction with true aspect recovery | ✅ | `ScanAndroidTest`, `PerspectiveAspectTest` |
| Manual rotation | ✅ | `renderUsesOriginalAndNeverModifiesIt` |
| Automatic rotation | 🟠 | 90° detection ✅ `DeskewTest`; upright choice uses OCR on device 🟡 |
| Skew correction | ✅ | `DeskewTest`, `deskewCorrectionOnRotatedPage` |
| Shadow reduction / background cleanup | ✅ | `shadowRemovalFlattensIllumination` |
| Brightness, contrast, noise reduction, text sharpening | 🟡 | implemented in `ImageOps`; not asserted by tests |
| Filters: original, grayscale, black & white | ✅ | `ScanAndroidTest` |
| Filters: enhanced, high contrast, document clean, photo, engineering | 🟡 | implemented; not asserted |
| Original preserved; undo/redo; reset | ✅ | original-untouched test; undo/redo ✅ `ScannerSessionTest` |
| Multipage: add, delete, rearrange, rotate, replace/rescan | ✅ | `ScannerSessionTest` |
| Import photos as pages; combine saved scans/PDFs | 🟡 | implemented in `ScannerViewModel` |
| Recovery of unsaved sessions | ✅ | `ScannerSessionTest` (simulated restart) |
| On-device OCR (ML Kit bundled, offline) | 🟡 | ⛔ ML Kit needs an Android device; not run here |
| OCR languages: English (Latin) | 🟡 | model bundled; untested here |
| OCR languages: Hindi, Marathi (Devanagari model) | 🟡 | model bundled; **support not verified** in this environment |
| Copy, search (highlight), export TXT, share text | 🟡 | UI |
| Searchable PDF with aligned invisible text layer | ✅ | `PdfTest` (fixture OCR, Latin + Devanagari extracted by PDFBox and `pdftotext`) |
| Single/multipage PDF | ✅ | `PdfTest` |
| PDF compression (quality) and compress existing PDF | ✅ | `PdfTest` |
| Merge, split, extract pages | ✅ | `PdfTest` |
| Password protection (AES-256) / removal | ✅ | `PdfTest` |
| Page sizes A4, Letter, Custom, Original | ✅ | `PdfTest`; A3/A5/Legal use the same code path (not individually asserted) |
| Quality Low/Medium/High/Original | ✅ | `PdfTest` (sizes strictly increase) |
| Estimated file size (labelled estimate) | ✅ | within ±40% in `PdfTest` |
| Export JPG, PNG, TXT | 🟡 | implemented in `ScannerViewModel.export` |

## Module C – Frames & branding

| Feature | Status | Evidence / notes |
|---|---|---|
| ≥ 20 original frames across all 12 categories | ✅ | 25 frames, `FramesTest` |
| Portrait, landscape, square variants | ✅ | every frame × 3 aspects rendered |
| Upload transparent PNG with transparency preserved | ✅ | `transparentPngFrameShowsPhotoThroughTransparency` |
| Upload SVG with safe rendering (no scripts/remote) | ✅ | `svgFrameRendersSafely` |
| Upload WebP / JPG backgrounds | 🟡 | same import path; content sniffing; not individually tested |
| Rename, duplicate, delete, categorise, preview, local storage | ✅ | `customFrameManagement` (categorise 🟡) |
| Frame editor: scale/rotate/position/opacity of frame, photo position/scale/crop, aspect, border, background, text/logo/watermark placement | 🟠 | all controls implemented; compositor tested for watermark/logo/transparency; gesture UI 🟡 |
| Touch gestures (move, pinch, rotate) | 🟡 | UI |
| Undo / redo | 🟡 | `FrameEditorViewModel` history |
| Dynamic fields (org, logo, event, project, department, user, date, time, location, lat, long, remarks, reference) | ✅ | `fieldResolverNeverInventsLocation`, painters render |
| Reusable templates | 🟠 | serialisation ✅; save/apply UI 🟡 |
| Live frame camera overlay matching output | 🟠 | geometry match ✅ `livePreviewGeometryMatchesOutput`; camera 🟡 |
| Frame new captures, gallery photos, scans, GeoProof photos | 🟡 | editor export path not unit-tested |
| Batch: frame, watermark, logo, template; individual / ZIP export; originals preserved; cancel | ✅ | `LibraryBatchBackupTest` (process, cancel, ZIP) |

## Projects, gallery, settings

| Feature | Status | Evidence / notes |
|---|---|---|
| Projects with all requested fields, default stamp & frame | 🟡 | UI + DAO; FK behaviour ✅ |
| Assign items to projects; everything works without projects | ✅ | capture tests without project; FK test |
| Gallery categories, search, sort, project filter | ✅ | `GalleryFilterTest`, `galleryListsItems` |
| Grid / list view, preview, PDF viewer, zoom | 🟡 | UI |
| Rename, duplicate, recycle bin, restore, retention purge | ✅ | `renameDuplicateBinRestorePurge` |
| Move, favourites, share, export (device / Save as…) | 🟡 | share copy stripping ✅ |
| Metadata view (stored + EXIF) | 🟡 | `ExifTools.summary` |
| Naming conventions (date/time, project, sequence, location, prefix) | ✅ | `FileNamerTest` |
| No accidental overwriting | ✅ | unique display names; random internal file names |
| Settings (all requested groups) | ✅ | rendered in `settingsShowsPrivacyAndGeotagControls`; individual toggles 🟡 |
| Local backup & restore | ✅ | `backupRoundTrip`, `backupRejectsZipSlip` |
| Storage management | 🟡 | UI |

## Privacy, offline, performance

| Feature | Status | Evidence / notes |
|---|---|---|
| No uploads without consent; no ads; no analytics | ✅ | no such code or SDKs; see ML Kit note in [PRIVACY.md](PRIVACY.md) |
| Foreground-only location; no background permission | ✅ | manifest has no `ACCESS_BACKGROUND_LOCATION`; tracker tied to lifecycle |
| Permission explanations, graceful denial | ✅ | camera denial UI test; location `NoPermission` state test |
| No broad storage permission; photo picker & scoped storage | ✅ | manifest review |
| Cloud auto-backup disabled for privacy | ✅ | `allowBackup=false`, extraction rules exclude everything |
| Strip location / sensitive metadata before sharing | ✅ | `ExifToolsTest`, `shareCopyStripsLocationButKeepsLibraryFile` |
| Offline operation of core features | 🟡 | by design (no network calls except opt-in geocoder/maps); not tested on device |
| Large image handling (pixel budget) | ✅ | `decodeRespectsPixelBudget` |
| Background processing, progress, cancellation | 🟠 | batch cancel ✅; other progress UI 🟡 |
| Protection during large PDF generation | 🟡 | one page in memory, temp-file storage, `.part` writes |
| Low-storage handling | 🟡 | `ensureSpace` checks; not simulated in tests |
| 16 KB page-size compatible native libraries | ✅ | ELF alignment check + `zipalign -P 16` |
| Release build with R8 / App Bundle | ✅ built | `assembleRelease`, `bundleRelease` succeed; ⛔ runtime of minified build not tested on device |
| Signed release APK / AAB | ⛔ | no signing credentials provided (none invented) |
