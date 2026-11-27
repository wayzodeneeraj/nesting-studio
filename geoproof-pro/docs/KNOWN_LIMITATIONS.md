# Known limitations

Honest list of gaps as of version 1.0.0.

## Verification

* **Not yet run on any phone or emulator.** The build environment had no hardware virtualisation
  and no device. Camera, sensors, GPS, OCR and system UI integrations are implemented against the
  documented Android/CameraX/ML Kit APIs but are unverified. Expect device-specific issues on first
  run; see the device test plan in [TEST_REPORT.md](TEST_REPORT.md).
* The R8-minified builds (*preview*, *release*) compile and package, but were not executed; keep
  rules in `app/proguard-rules.pro` in mind if a minified build crashes where debug does not.

## Camera

* The saved photo is cropped to the preview via CameraX `ViewPort`; on a small number of devices
  CameraX's crop handling has historically differed — verify Frame mode output on target devices.
* Shutter sound can be forced by Android in some regions (Japan, Korea) regardless of the setting.
* Very high-resolution sensors (50–200 MP) are decoded with a 32 MP budget when stamping/framing;
  "Maximum available" may therefore be downscaled for stamped or framed photos (Normal mode keeps
  the camera JPEG unchanged).
* No RAW / HDR / night modes; no video.

## GPS & maps

* Address lookup uses the platform `Geocoder`, which needs internet and a geocoder backend
  (normally Google Play services). On devices without one, addresses show "Address unavailable".
* Map thumbnails use OpenStreetMap's public tile server (opt-in). The OSM tile usage policy does
  not allow heavy commercial use; for a widely distributed commercial app configure a commercial
  tile provider URL in Settings → Map tile server.
* There is no interactive map view; "Open location in maps" hands off to an installed map app.
* Compass heading depends on sensor calibration; it is omitted when the device has no
  rotation-vector sensor.

## Scanner & OCR

* Edge detection is a classical computer-vision pipeline (no machine-learning model). It is
  verified on synthetic images; documents on similar-coloured backgrounds, heavy clutter or strong
  glare may need manual corner adjustment.
* Filters other than Original / Grayscale / Black & white / shadow removal are not covered by
  assertions, only by successful execution.
* OCR uses Google ML Kit's bundled Latin and Devanagari models. ML Kit documents Devanagari support
  for Hindi and Marathi, but **recognition quality was not verified** here. Handwriting is not
  supported by these models.
* Auto-rotate decides 0° vs 180° (or 90° vs 270°) using OCR; pages with little text may not rotate.
* In searchable PDFs, characters outside the bundled text-layer font's coverage (e.g. CJK) are
  replaced with `?` in the hidden text layer (the visible page image is unaffected).
* Android's built-in PDF preview cannot open password-protected PDFs; they open in other viewers.

## Frames

* Custom SVG support follows AndroidSVG: scripts, external images and some advanced filters are
  ignored (by design, for safety).
* Built-in frame text uses system fonts; very long field values are truncated with an ellipsis.

## App-wide

* UI text is English only (strings are in Kotlin, not yet extracted to resources for translation).
* Accessibility has not been audited with TalkBack.
* Copies already saved to the device gallery are not deleted when an item is deleted inside
  GeoProof (they belong to the user's gallery).
* Google ML Kit may send anonymous usage/performance metrics to Google (see [PRIVACY.md](PRIVACY.md)).
* No release signing configuration is included (no credentials were provided).
* Backup files are not encrypted; store them somewhere private.
