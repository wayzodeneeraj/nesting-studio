# Database schema

Room database `geoproof.db`, **version 1**. The machine-readable schema is exported to
`app/schemas/com.geoproof.pro.data.db.AppDatabase/1.json`; future versions must add a Room
migration and export a new schema file.

## `media` — every photo, scan, PDF and text file in the library

| Column | Type | Null | Notes |
|---|---|---|---|
| id | INTEGER PK | no | auto-increment |
| type | TEXT | no | `PHOTO`, `GPS_PHOTO`, `FRAMED_PHOTO`, `SCAN`, `PDF`, `TEXT` |
| displayName | TEXT | no | user-facing name; kept unique (`Name (2)`, …) |
| fileName | TEXT | no | path relative to `filesDir/library` |
| mimeType | TEXT | no | |
| sizeBytes, width, height, pageCount | INTEGER | no | |
| createdAt, modifiedAt | INTEGER | no | epoch ms |
| projectId | INTEGER | yes | FK → `projects.id`, **ON DELETE SET NULL** |
| favorite | INTEGER (bool) | no | |
| deletedAt | INTEGER | yes | non-null = in recycle bin |
| originalFileName | TEXT | yes | preserved unmodified original |
| thumbFileName | TEXT | yes | 384 px JPEG thumbnail |
| latitude, longitude | REAL | yes | **only from a real device fix or the file's own EXIF** |
| accuracyM, altitudeM, bearingDeg | REAL | yes | |
| locationProvider | TEXT | yes | `gps`, `network`, `fused` or `exif` |
| locationTime | INTEGER | yes | fix time (epoch ms) |
| mockLocation | INTEGER (bool) | no | device reported a mock location |
| address | TEXT | yes | geocoder result (opt-in) |
| remarks, referenceNo | TEXT | yes | user remarks; reference such as `GP-2026-0007` |
| ocrText | TEXT | yes | recognised text (searchable in the gallery) |
| galleryUri | TEXT | yes | MediaStore URI of the shared device copy |
| source | TEXT | yes | Camera, Scanner, Import, Frame editor, Batch, PDF tools |
| hidden | INTEGER (bool) | no | helper files not shown in the gallery |

Indices: `projectId`, `type`, `deletedAt`, `createdAt`.

## `projects`

| Column | Type | Null | Notes |
|---|---|---|---|
| id | INTEGER PK | no | |
| name | TEXT | no | |
| code | TEXT | no | project ID |
| clientName, organization, location, description | TEXT | no | |
| logoPath | TEXT | yes | absolute path inside `library/logos` |
| defaultStampTemplateId | INTEGER | yes | → `stamp_templates.id` (applied when the project is activated) |
| defaultFrameKey | TEXT | yes | `builtin:<key>`, `custom:<id>` or `template:<id>` |
| createdAt, updatedAt | INTEGER | no | |

## `stamp_templates`
`id`, `name`, `configJson` (serialised `StampConfig`), `createdAt`, `updatedAt`.

## `frame_assets` — imported custom frames
`id`, `name`, `category` (`FrameCategory` name), `filePath` (relative), `mimeType`
(`image/png|webp|jpeg|svg+xml`), `width`, `height`, `hasTransparency`, `createdAt`.

## `frame_templates`
`id`, `name`, `configJson` (serialised `FrameDocument`), `createdAt`, `updatedAt`.

## `scan_sessions` — unsaved scanner sessions (crash / restart recovery)
`id`, `title`, `stateJson` (serialised `ScanSessionState`: mode, pages with original path,
corners, rotation, skew, filter, adjustments, OCR), `active`, `createdAt`, `updatedAt`.

## Settings (DataStore, not Room)

`AppSettings` (see `data/settings/AppSettings.kt`) is stored as a single JSON document in the
Preferences DataStore `settings`. Unknown keys are ignored and missing keys take defaults, so the
model can evolve without migrations. It contains camera defaults, geotag switches, the current
`StampConfig`, format choices, naming rule and counters, privacy options, profile/branding defaults
and the active project.

## Files on disk

```
filesDir/library/
  media/       library files (JPEG, PNG, PDF, TXT)
  originals/   untouched originals of stamped / framed captures
  thumbs/      gallery thumbnails
  frames/      imported custom frames
  logos/       logos (profile, projects, stamps, frame documents)
  scans/<id>/  scanner session originals and previews
  work/        temporary files (cleaned after 24 h)
cacheDir/      share copies, capture buffers, OSM tile cache (7 days)
```

## Backup format

A ZIP containing `manifest.json` (format 1), `settings.json`, `projects.json`,
`stamp_templates.json`, `frame_templates.json`, `frame_assets.json`, `files/frames/**`,
`files/logos/**` and optionally `media.json` + `files/media|originals|thumbs/**`. Absolute library
paths are stored as `lib:<relative>` and remapped on restore; restore merges with new IDs and
remaps project / frame references. Entries escaping the library directory are rejected.
