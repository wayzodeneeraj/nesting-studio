# GeoProof Pro – User manual

GeoProof Pro is a camera, document scanner and photo-branding app. You can start capturing at once:
no registration, login or project is needed. Everything is stored on your phone.

## 1. Home screen

* **Capture now** card – opens the camera; the *Normal*, *GPS* and *Frame* buttons open it directly
  in that mode.
* **Camera, Scanner, Frames, Gallery** – the four main areas (also in the bottom bar).
* **Projects, Templates, PDF tools, Help** – secondary tools. The gear opens **Settings**.
* An *Unfinished scan* banner appears when a scan was interrupted; tap it to resume.
* *Settings → Open app on* can start the app directly in the Camera or Scanner.

## 2. Camera

### Modes
Swipe-free mode tabs above the shutter: **NORMAL**, **GPS**, **FRAME**.

* **Normal** – plain photos. No location is collected or saved.
* **GPS** – adds a visible information stamp and/or location in the photo's EXIF metadata.
* **Frame** – shows the selected frame over the live preview. The saved photo matches what you see.

### Controls
Top bar: back, flash (off → auto → on → torch), timer (off → 3 → 5 → 10 s), grid, exposure,
camera settings. Tap the preview to focus; pinch to zoom. Bottom: last photo (opens it), shutter,
switch front/rear camera. If camera access is denied you can still import photos.

**Camera settings** (gear): resolution, 4:3 / 16:9, JPEG quality, quality vs speed, grid, shutter
sound, mirror front camera, visible stamp, GPS in EXIF, and a link to the stamp editor.

### GPS mode
* The **GPS chip** shows status: green = current fix with accuracy and satellites; amber =
  searching or weak fix; red = location off or not allowed. Tap it for details (latitude,
  longitude, accuracy, altitude, provider, fix age, compass) and the address-lookup switch.
* When you press the shutter without a current fix, GeoProof asks you to **wait**, **capture
  without location**, or explicitly **use the last reported fix**. It never estimates a location.
* Chips under the preview: **project** (assigns new photos), **remarks** (printed on stamps),
  **stamp** (opens the editor).
* Geotagging combinations (Settings or camera settings):

  | Visible stamp | GPS in EXIF | Result |
  |---|---|---|
  | on | on | stamp drawn, coordinates in file metadata |
  | on | off | stamp drawn, **no** GPS metadata in the file |
  | off | on | photo unchanged, coordinates only in metadata |
  | off | off | no location anywhere |

### Customising the GPS stamp
*Settings → Default GPS stamp* or the **Stamp** chip:

* 8 styles: Minimal GPS, Engineering site inspection, Construction site, Educational institute,
  Industrial inspection, Research documentation, Map style, Corporate branding.
* Fields are grouped into *Information from GPS & sensors* (latitude, longitude, accuracy,
  altitude, address, city, state, country, postal code, compass) and *Information you enter*
  (date, time, project, organization, remarks, reference no., logo). Accuracy always shows the
  source (GPS / Network) so derived values are distinguishable from typed ones.
* Header title, labels on/off, position (6), width, font (5) and size, text / label / background /
  accent colours, background opacity, logo and its placement, date format, 12/24 h, decimal or DMS.
* **Map thumbnail** requires *Online maps* (off by default). Offline the stamp says "Map unavailable".
* Save the result as a template (💾) and load it later (📁).

The preview uses sample values unless the device has a current GPS fix.

## 3. Scanner

1. Choose a mode at the top: Document, Multipage, ID card, Business card, Receipt, Invoice, Book
   page, Certificate, Whiteboard, Engineering drawing, Photograph. The mode selects a suitable filter
   (and the exact aspect ratio for ID / business cards).
2. Point at the document. A teal outline shows the detected edges. Tap the **A** icon for
   auto-capture when the outline is steady. Use the photo icon to import existing pictures.
3. **Adjust corners** – drag the four handles (a magnifier helps); *Auto detect* and *Full page* are
   available.
4. **Edit** – filters (Original, Enhanced colour, Grayscale, Black & white, High contrast, Document
   clean, Photograph, Engineering drawing), rotate, auto-rotate, straighten (deskew), brightness,
   contrast, skew slider, shadow removal, sharpen, noise reduction, show original, undo/redo,
   reset. The captured original is never changed.
5. **Pages** – rename the document, reorder (Move earlier/later), rotate, adjust, rescan/replace or
   delete pages; *Add page*, *Import*, or *Combine* with previously saved scans and PDFs.
6. **Text recognition** (T icon) – choose Latin or Devanagari script, recognise all pages, search
   with highlighting, copy, share or save as TXT. Recognition runs on the phone.
7. **Export** – PDF, JPG, PNG or TXT. For PDF choose page size (A4, A3, A5, Letter, Legal, original
   size or custom mm), margins, quality, *Searchable PDF* (adds hidden text from OCR) and an optional
   password (AES-256). An estimated file size is shown. Optionally save a copy to Download.

Unfinished scans are saved automatically. If the app closes, the scanner offers to resume.

## 4. Frames & branding

* **Library** – 25 built-in frames in 12 categories (corporate, education, industrial, construction,
  engineering, research, workshop, event, certificate, minimal, social, photography). Tap a frame to
  apply it to a photo, use it in the Frame camera, or open it in the editor.
* **My frames** – import PNG / WebP (transparent overlays), JPG (backgrounds) or SVG. Rename,
  categorise, duplicate or delete them.
* **Templates** – saved editor set-ups (frame, fields, logo, watermark, colours).

### Frame editor
* Choose which layer gestures affect: **Photo, Frame (custom frames), Text, Logo, Watermark**; then
  drag to move, pinch to resize, two-finger twist to rotate. Undo/redo at the top.
* Tabs: **Frame** (choose frame, border thickness, title, accent colour, which information fields
  the frame shows, custom-frame mode/opacity/scale/rotation), **Photo** (scale, rotation, fill),
  **Canvas** (aspect ratio, background colour), **Fields** (organization, event, project,
  department, user name, remarks, location text; optional movable text block),
  **Logo** (show, choose, anchor, size, opacity), **Watermark** (text or logo, tiled, opacity, size,
  rotation, colour).
* Date, time and location come from the photo's own data; if a photo has no location, location
  fields stay empty unless you type a location.
* ✓ saves a new framed photo (the original is kept). 💾 saves a template.

### Batch processing
*Frames → Batch apply* (device photos) or select photos in the Gallery and tap the frame icon.
Choose a frame, template, watermark, logo or full branding, preview on the first photo, and
process. You can cancel at any time. Then export as ZIP, save copies to the device gallery or share.

## 5. Gallery

* Categories: All, Photos, GPS photos, Framed, Scans, PDFs, Text, Favourites; filter by project.
* Search finds names, addresses, remarks, reference numbers, project names and recognised text.
* Sort by newest, oldest, name or size; switch grid / list.
* Long-press to select several items: share, apply frame/branding, merge PDFs, move to project,
  save to device, delete.
* Viewer: swipe between items, pinch / double-tap to zoom, read PDFs page by page. Menu: rename,
  duplicate, move, apply frame, save to device storage, save as…, open with another app, open
  location in maps, view preserved original, delete. ⓘ shows details including GPS source and
  embedded EXIF.
* **Sharing** lets you remove GPS location or all sensitive metadata from the shared copy.
* **Recycle bin** – deleted items can be restored until the retention period ends (Settings).

## 6. Projects

Optional. A project has name, project ID, client, organization, location, description, logo,
default GPS stamp and default frame. **Set as active project** applies its defaults and assigns new
captures and scans to it. Project pages list their items and can export them as a ZIP.

## 7. PDF tools

Add PDFs from the device or the gallery, then merge, split into files of N pages, extract pages
(e.g. `1-3, 5`), compress (re-encode images), protect with a password or remove a password.
Results are new PDFs in the gallery.

## 8. Settings

Profile & branding (organization, department, name, logo) · Camera defaults · GPS stamp & location
(visible stamp, EXIF GPS, address lookup, online maps, tile server) · Date / time / coordinate
formats · Default frame · Scanner & PDF defaults (filter, auto-capture, PDF quality, page size,
OCR script) · File naming (prefix, date/time, project, sequence, city) and reference prefix · Keep
originals · Save copies to device gallery · Recycle-bin retention · Privacy · Theme · Language ·
Backup & restore · Storage management · Permissions · Help.

**Backup** creates a ZIP wherever you choose (optionally including all photos and documents).
**Restore** adds its content to the current data.

## 9. Permissions

* **Camera** – only while the camera or scanner is open.
* **Location** – only in GPS / Frame mode while the screen is visible; never in the background.
  "Approximate" location works but is flagged; allow "Precise" for accurate stamps.
* No storage permission is needed.
