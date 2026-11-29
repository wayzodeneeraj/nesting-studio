# Test report

**Date:** 2026-11-27 · **Build:** 1.0.0 (versionCode 1) · **Command:** `./gradlew testDebugUnitTest`

## Summary

| Category | Count | Result |
|---|---|---|
| Automated JVM unit tests (pure Kotlin) | 29 | ✅ all passed |
| Automated Robolectric tests (real Android framework + native Skia graphics on the JVM) | 72 | ✅ all passed |
| **Total automated tests** | **101** | **101 passed, 0 failed, 0 skipped** |
| Android lint (`lintDebug`) | — | 0 errors, 66 warnings (dependency-update notices, KTX style hints, library code) |
| Emulator tests | 0 | ⛔ not possible: no hardware virtualisation (KVM) on the build machine |
| Physical device tests (manual, by the app owner) | 5 checks | ✅ all reported working — see below |
| CI build on GitHub Actions (tests + lint + preview APKs) | run #1 | ✅ success |

Robolectric runs Android 15 (API 35) framework code inside the JVM with `GraphicsMode.NATIVE`,
so `Bitmap`, `Canvas`, `Matrix`, `ExifInterface`, `Room`/SQLite, `LocationManager` (shadowed) and
Compose UI really execute. It does **not** provide camera hardware, sensors, GPS satellites, Google
ML Kit models, or real `MediaStore`/photo-picker behaviour; those parts are listed as untested.

## Results by suite

| Suite | Type | Tests | What it verifies |
|---|---|---|---|
| `core.FormattersTest` | JVM | 7 | DMS/decimal coordinates (incl. rounding carry, S/W), locale-independent decimals, compass points, time-zone label, sizes, accuracy |
| `core.FileNamerTest` | JVM | 4 | naming rule, never-empty names, `Name (2)` uniqueness, illegal characters removed |
| `scanner.EdgeDetectorTest` | JVM | 6 | document detection on synthetic photos: axis-aligned, perspective, rotated + shadow, low contrast (corner error < 2–3 % of diagonal); noise rejected; corner order |
| `scanner.GeometryTest` | JVM | 2 | homography maps corners exactly; convex hull / max-area quad |
| `scanner.PerspectiveAspectTest` | JVM | 3 | true aspect of A4 and ID-card rectangles projected through a pinhole camera; fallback when fronto-parallel |
| `scanner.DeskewTest` | JVM | 4 | ±skew estimation within 0.6°, straight page ≈ 0°, 90° rotation detection |
| `data.GalleryFilterTest` | JVM | 3 | categories, search over OCR text / address / project name, sorting, project filter |
| `scanner.ScanAndroidTest` | Robolectric | 6 | detection on Android bitmaps, warp to true A4 proportions, ID-card aspect, render from untouched original (hash unchanged), B&W output purity, deskew on drawn text, grayscale, shadow flattening (paper σ reduced > 65 %) |
| `stamp.StampRendererTest` | Robolectric | 7 | no-fix → "Location unavailable" and no coordinates; exact coordinates + provider; mock flag; "Address unavailable"; all 8 styles × 6 positions × 2 orientations inside image; preview/output proportional; pixels change only in stamp area |
| `imaging.ExifToolsTest` | Robolectric | 7 | GPS written when enabled (lat/long, method, direction, camera tags, orientation, software); none when disabled or without fix; strip location / sensitive tags; EXIF orientation applied on decode; pixel budget |
| `imaging.ExifDateTest` | Robolectric | 1 | EXIF capture date with time-zone offset |
| `data.CaptureProcessorTest` | Robolectric | 8 | full capture pipeline on camera-like JPEGs: Normal (no GPS), GPS stamp+EXIF, stamp only, EXIF only (original JPEG kept), neither (no location anywhere), no fix (nothing invented), Frame mode, reference/sequence increments |
| `pdf.PdfTest` | Robolectric | 8 | 3-page A4 searchable PDF verified with **desktop Apache PDFBox 3** and **poppler `pdftotext`** (Latin and Devanagari "नमस्ते महाराष्ट्र" extracted); JPEG page images; no text when not searchable; Letter/custom/original page sizes; quality ordering and estimate accuracy; AES-256 password; merge/split/extract/compress |
| `frames.FramesTest` | Robolectric | 11 | 25 frames / 12 categories; every frame × 3 aspects; live-preview vs output geometry; transparent PNG overlay; SVG (with script and remote image ignored); unsupported format rejected; rename/duplicate/delete; no invented location fields; watermark + logo layers; never paints outside bounds (regression); template JSON round-trip |
| `data.LibraryBatchBackupTest` | Robolectric | 8 | thumbnails + unique names; rename/duplicate/bin/restore/retention purge; project delete keeps items; share copy strips GPS but library file keeps it; batch output with originals preserved and EXIF location only where present; batch cancellation; ZIP unique entry names; backup → restore round trip; zip-slip rejected |
| `location.LocationTest` | Robolectric | 5 | permission denied state; exact platform fix passed through unchanged; location-off state; current-fix rules (age/accuracy); fix selection |
| `ui.ScannerSessionTest` | Robolectric | 1 | multipage add / reorder / rotate / filter / undo / redo / delete / replace, autosave and recovery after simulated restart, finish clears session |
| `ui.UiScreensTest` | Robolectric (Compose) | 9 | Home (light/dark), camera permission-denied UI, stamp editor, frames library, frame editor, gallery, settings, PDF tools render with real ViewModels; screenshots saved |
| `ui.IconExportTest` | Robolectric | 1 | launcher icon renders (exports 512 px Play icon) |

## Requested test areas

| Requested test | Result |
|---|---|
| Camera capture | 🟡 Post-processing ✅ automated; actual CameraX capture ⛔ needs a device |
| Camera switching | ⛔ device |
| GPS-enabled capture | ✅ pipeline (`CaptureProcessorTest`) with injected fix; real GPS ⛔ device |
| Capture without geotagging | ✅ |
| EXIF metadata removal | ✅ |
| GPS permission denial | ✅ tracker state; dialog UI 🟡 |
| Camera permission denial | ✅ UI test |
| Offline operation | 🟡 by design; no network calls in core paths; not run on a device |
| Document edge detection | ✅ synthetic images; real photos ⛔ device |
| Perspective correction | ✅ |
| Multipage scanning | ✅ session logic; camera ⛔ |
| OCR | ⛔ ML Kit requires an Android device; text-layer writer ✅ with fixture |
| PDF generation | ✅ |
| Frame upload | ✅ PNG, SVG |
| Transparent PNG rendering | ✅ |
| Live frame preview | ✅ geometry equivalence; camera ⛔ |
| Batch processing | ✅ |
| File sharing | ✅ share-copy preparation; Android share sheet 🟡 |
| Project management | ✅ DB behaviour; UI 🟡 |
| Portrait and landscape orientation | ✅ stamps/frames both orientations; rotating device ⛔ |
| Large image processing | ✅ pixel-budget decode; 12 MP rendering in capture tests is 1600×1200 — full 50 MP device photos ⛔ |
| Application restart | ✅ scanner session recovery; settings persisted in DataStore |
| Low storage conditions | 🟡 checks implemented (`ensureSpace`); not simulated |

## Bugs found and fixed by testing

1. **Wrong document aspect under perspective** – output size used longest opposite edges; replaced
   with Zhang & He aspect recovery (now true A4 within 0.05).
2. **Deskew confidence** – a 45° baseline could out-score real text lines; switched to a median baseline.
3. **Custom frame import** failed when a provider reported no MIME type; now detected from file
   content (magic bytes).
4. **Frame backgrounds painted outside their area** in Compose previews (found in screenshots);
   compositor now clips to its canvas (regression test added).
5. **Time zone printed as "GMTZ"** at UTC offset (found in screenshots); fixed with test.
6. **Lint errors**: restricted `ExifInterface` date API replaced with own parser (test added);
   permission annotation; allocatable-space check.
7. Camera mode switches no longer silently overwrite the *default camera mode* setting; live stamp
   preview uses the configured reference prefix.

## Physical device smoke test (manual)

Performed by the app owner on their own Android phone with
`GeoProofPro-1.0.0-preview-arm64.apk` (R8-optimised preview build), 2026-11-29. Device model and
Android version were not recorded. Results as reported by the owner:

| # | Check | Result |
|---|---|---|
| 1 | App installs and the home screen opens | ✅ working |
| 2 | Camera – Normal mode capture, photo opens from the thumbnail | ✅ working |
| 3 | Camera – GPS mode: fix acquired, stamp with coordinates on the photo | ✅ working |
| 4 | Scanner – live outline, capture, edit steps, PDF export | ✅ working |
| 5 | Frames – apply a frame to a device photo and save | ✅ working |

This also confirms that the R8-minified build runs. Everything not listed above is still
unverified on a device.

## Not yet tested — recommended device test plan

Run on at least one recent Pixel/Samsung (Android 14–16) and one Android 10 mid-range phone:
camera modes, flash/zoom/focus/exposure, front camera mirroring, frame-mode preview vs saved photo,
GPS fix acquisition outdoors and indoors, location permission flows (precise/approximate/deny),
address lookup and map thumbnails online/offline, live document detection and auto-capture on real
paper, OCR on English, Hindi and Marathi documents, PDF opening in common viewers, MediaStore
copies appearing in the system gallery, share sheet, backup to Drive folder via SAF, rotation,
low-storage behaviour, and the R8-minified *preview* build end-to-end.
