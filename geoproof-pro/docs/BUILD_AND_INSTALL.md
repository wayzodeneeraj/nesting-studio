# Installation and build instructions

## 1. Installing on an Android phone (side-loading)

| File | Use |
|---|---|
| `app-arm64-v8a-preview.apk` (~23 MB) | **Recommended.** Optimised (R8) build for 64-bit ARM phones (almost all phones since 2017). |
| `app-armeabi-v7a-preview.apk` (~19 MB) | Older 32-bit ARM phones. |
| `app-universal-preview.apk` (~53 MB) | Works on any supported device if unsure. |
| `app-*-debug.apk` (~100 MB) | Unoptimised debug build (debuggable, larger). For developers. |

Steps:

1. Copy the APK to the phone (USB, Drive, e-mail, or download it directly).
2. Open it from the Files app. Android asks to allow installing from that source → *Settings* → allow.
3. Tap **Install**. The app appears as **GeoProof Pro**.

Notes

* The *preview* and *debug* builds have different package names (`com.geoproof.pro.preview`,
  `com.geoproof.pro.debug`), so they install side by side and never collide with a future Play
  Store release (`com.geoproof.pro`).
* Both are signed with the **project debug key** in `keystore/debug.keystore`, so newer builds of
  the same variant install as updates. This key is public and must never be used for Play releases.
* Requires Android 10 or newer.

## 2. Building from source

### Prerequisites

* JDK 17 or newer (built here with OpenJDK 21).
* Android SDK with **Platform 36** and **Build-Tools 35.0.0** (Android Studio Narwhal or newer
  installs these automatically).
* Internet access for the first build (Gradle, Google Maven, Maven Central).

Create `local.properties` (Android Studio does this for you):

```
sdk.dir=/path/to/Android/sdk
```

### Commands

```bash
cd geoproof-pro
./gradlew assembleDebug        # app/build/outputs/apk/debug/*.apk
./gradlew assemblePreview      # optimised, debug-signed: app/build/outputs/apk/preview/*.apk
./gradlew testDebugUnitTest    # 101 JVM + Robolectric tests
./gradlew lintDebug            # Android lint (0 errors at time of writing)
./gradlew assembleRelease      # unsigned unless signing is configured (see below)
./gradlew bundleRelease        # Android App Bundle: app/build/outputs/bundle/release/app-release.aab
```

Per-ABI APKs plus a universal APK are produced for APK builds. ABI splits are switched off
automatically when building an App Bundle (an AGP limitation; Play generates ABI splits itself).

### Toolchain versions (pinned in `gradle/libs.versions.toml`)

Gradle 8.14.3 · Android Gradle Plugin 8.11.1 · Kotlin 2.2.0 · KSP 2.2.0-2.0.2 · Compose BOM
2025.07.00 · CameraX 1.4.2 · Room 2.7.2 · ML Kit Text Recognition 16.0.1 · PdfBox-Android 2.0.27.0 ·
compileSdk / targetSdk 36 · minSdk 29.

`settings.gradle.kts` lists Google's official Maven Central mirror before `mavenCentral()` (the
build environment hit Maven Central rate limits); remove it if you prefer.

## 3. Release signing and Play Store publication

No release signing credentials exist in this repository, and none were invented. To sign:

1. Create an upload key (keep it safe and backed up):
   ```bash
   keytool -genkeypair -v -keystore keystore/upload.jks -alias upload \
           -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Create `geoproof-pro/keystore.properties` (git-ignored):
   ```properties
   storeFile=keystore/upload.jks
   storePassword=...
   keyAlias=upload
   keyPassword=...
   ```
   or set `GEOPROOF_STORE_FILE`, `GEOPROOF_STORE_PASSWORD`, `GEOPROOF_KEY_ALIAS`,
   `GEOPROOF_KEY_PASSWORD` in CI.
3. `./gradlew bundleRelease` → upload `app-release.aab` to Play Console with **Play App Signing**.

Before publishing also:

* Increase `versionCode` / `versionName` in `app/build.gradle.kts` for every upload.
* Complete the *Data safety* form using [PRIVACY.md](PRIVACY.md) and publish a privacy policy URL.
* Test the release build on real devices (see [KNOWN_LIMITATIONS.md](KNOWN_LIMITATIONS.md)).
* All bundled native libraries were verified to be **16 KB page-size aligned** (required by Play
  for apps targeting Android 15+).

## 4. Continuous integration

`.github/workflows/geoproof-android.yml` builds, tests and lints on every push that touches
`geoproof-pro/**`, and uploads the preview APKs and test reports as workflow artifacts.

## 5. Regenerating assets

* Launcher icon PNGs: `./gradlew testDebugUnitTest --tests '*IconExportTest'` → `app/build/icon/`.
* Screenshots: `./gradlew testDebugUnitTest --tests '*UiScreensTest'` → `app/build/screenshots/`.
* OCR text-layer font: `pip install fonttools && python3 tools/make_ocr_font.py app/src/main/assets/fonts/GeoProofOcrLayer.ttf`.
