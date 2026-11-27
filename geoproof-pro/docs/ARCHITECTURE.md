# Architecture

GeoProof Pro is a single-module Android app (`:app`) written in Kotlin with Jetpack Compose,
following MVVM: Compose screens observe `StateFlow`s from `ViewModel`s, which call plain Kotlin
"engine" classes. A small manual dependency container (`AppContainer`, created in
`GeoProofApp.onCreate`) wires everything; there is no reflection-based DI.

```
 ┌──────────────── UI (Compose, Material 3) ─────────────────┐
 │ Home · Camera · StampEditor · Scanner(Capture/Crop/Edit/   │
 │ Pages/OCR/Export) · Frames · FrameEditor · Batch · Gallery │
 │ Viewer · RecycleBin · Projects · Settings · PDF tools      │
 └───────────────┬───────────────────────────────────────────┘
                 │ StateFlow / events
 ┌───────────────▼──────────────── ViewModels ───────────────┐
 │ CameraVM · ScannerVM (graph-scoped) · FrameEditorVM · …    │
 └───────────────┬───────────────────────────────────────────┘
                 │
 ┌───────────────▼──────────── Engines (no UI) ──────────────┐
 │ location/  LocationTracker (LocationManager, GNSS status), │
 │            AddressResolver (Geocoder, opt-in), Compass,    │
 │            MapTiles (OSM, opt-in)                          │
 │ stamp/     StampRenderer (8 styles, size-relative)         │
 │ imaging/   BitmapIO, ExifTools (write/strip GPS)           │
 │ scanner/   ImageOps, EdgeDetector, Geometry, Perspective-  │
 │            Aspect, Deskew, ScanFilters, ScanProcessor      │
 │ ocr/       OcrEngine (ML Kit bundled Latin + Devanagari)   │
 │ pdf/       PdfBuilder (JPEG pages + invisible text layer,  │
 │            AES-256), PdfTools (merge/split/extract/…)      │
 │ frames/    BuiltInFrames, Painters, FrameCompositor,       │
 │            CustomFrameStore (PNG/WebP/JPG/SVG), Fields     │
 │ batch/     BatchProcessor + ZIP     backup/ BackupManager   │
 └───────────────┬───────────────────────────────────────────┘
                 │
 ┌───────────────▼──────────────── Data ─────────────────────┐
 │ Room (AppDatabase v1)   DataStore (AppSettings as JSON)    │
 │ MediaLibrary: filesDir/library/{media,originals,thumbs,    │
 │   frames,logos,scans,work} + MediaStore export + sharing   │
 │ CaptureProcessor: raw camera JPEG → stamped/framed item    │
 └────────────────────────────────────────────────────────────┘
```

## Key design decisions

### Storage: private library + optional shared copy
All items live in app-private storage (`filesDir/library`), which gives reliable rename,
duplicate, move, recycle bin and metadata control on every Android version without storage
permissions. When *Save copies to device gallery* is on (default), a copy is inserted through
`MediaStore` into `Pictures/GeoProof Pro` (images) or `Download/GeoProof Pro` (PDF/TXT). Imports use
the system photo picker / Storage Access Framework. **Originals are never modified**: every edit
produces a new file, and stamped/framed captures keep the untouched capture in `originals/`.

### Camera: WYSIWYG through CameraX ViewPort
`Preview` and `ImageCapture` are bound in a `UseCaseGroup` with the `PreviewView`'s `ViewPort`, so
the saved photo is cropped to exactly what the preview shows. In Frame mode the `PreviewView` is
sized and positioned at the frame's photo window; the frame overlay is drawn by the same
`FrameCompositor` that renders the final file. Stamp and frame geometry is proportional to the
canvas size, so a preview-sized render and the full-resolution render match (verified by tests).

### Location: real fixes only
`LocationTracker` uses `LocationManager` (GPS + network providers; no Play services dependency,
works offline) and only runs while the camera screen is in the foreground. A fix is "current"
when ≤ 2 min old and ≤ 100 m accuracy. Without a current fix the user explicitly chooses: wait,
capture without location, or use the last reported fix (labelled with its age and accuracy).
Mock locations are flagged on the stamp and in metadata. Address lookup and map tiles are opt-in
because they send coordinates to online services.

### EXIF privacy
Processed images are re-encoded (no metadata) and only a whitelist of camera tags is copied back.
GPS tags are written only when *GPS in EXIF* is on **and** a fix was accepted. When nothing was
modified (Normal mode, GPS mode without visible stamp) the camera JPEG is kept and only its EXIF is
edited. Sharing creates separate copies, optionally with GPS or all sensitive metadata stripped.

### Scanner: pure Kotlin, no native image library
Edge detection, filters and deskew are implemented in Kotlin on `IntArray` pixels (`scanner/`), so
they are unit-testable on the JVM and add no native-library size. Pipeline: downscale → Gaussian
blur → Canny → dilate → connected components → convex hull → Douglas–Peucker → max-area
quadrilateral → validation (area, convexity, angles, fill) with an Otsu brightness segmentation as
a second candidate source. Perspective correction uses Android's native `Matrix.setPolyToPoly`.
The output aspect ratio is recovered from the perspective (Zhang & He focal-length method) with an
edge-length fallback. Each page stores its untouched original plus parameters (corners, rotation,
skew, filter, adjustments), so every edit is re-derived from the original and undo/redo is cheap.
Sessions are persisted to Room (`scan_sessions`) after every change for crash/restart recovery.

### PDF: PdfBox-Android
Pages are embedded as JPEG (quality/resolution per setting → meaningful compression and an honest
size estimate). For searchable PDFs, OCR word boxes are written as an invisible text layer (render
mode 3). Because Devanagari cannot be encoded with standard PDF fonts, the layer uses a generated
font of distinct empty glyphs (`assets/fonts/GeoProofOcrLayer.ttf`, built by
`tools/make_ocr_font.py`) covering Latin, Devanagari, Greek, Cyrillic and common symbols; text
extraction therefore returns the real Unicode. Encryption uses AES-256 (`StandardProtectionPolicy`).

### Frames: vector painters + one compositor
The 25 built-in frames are drawn with `Canvas` vector operations (14 parameterised painters ×
palettes), so they are resolution-independent and contain no third-party artwork. A
`FrameDocument` (serialisable) describes frame, aspect, transforms of photo/frame/text/logo/
watermark layers, dynamic field values and colours; it is used by the editor, the live camera,
templates and batch processing. Custom SVGs are rendered by AndroidSVG without scripts or external
resource resolution.

### Navigation
Type-safe Navigation Compose routes (`@Serializable`). The scanner is a nested graph whose
`ScannerViewModel` is scoped to the graph, shared by capture/crop/edit/pages/OCR/export screens.

## Threading and memory

* Image work runs on `Dispatchers.Default`, I/O on `Dispatchers.IO`.
* Decoding is bounded (`BitmapIO.DEFAULT_MAX_PIXELS` = 32 MP; scanner pages ≤ 3500 px; editor
  previews ≤ 2048 px); `android:largeHeap` is enabled.
* PDF generation loads one page bitmap at a time and uses PdfBox mixed memory/temp-file storage,
  writes to a `.part` file and renames on success.
* Free space is checked before large writes (`LowStorageException`).
* Batch and PDF exports are cancellable coroutines with progress reporting.
