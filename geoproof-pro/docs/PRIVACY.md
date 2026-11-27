# Privacy policy (draft) and Play "Data safety" notes

*This is a draft for the app owner to review, complete with contact details, and publish at a
public URL before Play Store release. It describes the behaviour of the code in this repository.*

## Summary

GeoProof Pro works on your device. It has no user accounts, no advertising and no analytics or
crash-reporting SDKs. The developer does not receive your photos, documents, locations or text.

## What the app accesses

| Data | When | Purpose | Leaves the device? |
|---|---|---|---|
| Camera | Camera / scanner screens only | Taking photos, scanning | No |
| Precise or approximate location | Only in GPS / Frame camera while visible; never in background | GPS stamps, EXIF geotags, location fields | Only if you enable *Address lookup* or *Online maps* (below), or share/export files containing it |
| Photos and files you pick | When you import, frame, scan or use PDF tools | Editing and conversion | No |
| Photos, scans, PDFs you create | Stored in app storage; optional copy in Pictures / Download | Your library | Only when you share or export |

## Optional online features (off by default)

* **Address lookup** sends the coordinates of your current location to the device's geocoding
  service (on most phones operated by Google) to obtain an address.
* **Online map thumbnails** download map tiles from OpenStreetMap (or a tile server you configure),
  which reveals the approximate area of your location to that server.

## Third-party processing

Text recognition uses Google ML Kit's on-device models bundled in the app. Images and recognised
text are processed on the device and not sent to Google. According to Google's ML Kit terms, ML Kit
may contact Google servers for things such as bug fixes or model updates and may send metrics
about the performance and use of the ML Kit APIs; this does not include your images or text.

## Storage, sharing and deletion

* Files are stored in the app's private storage; Android cloud backup of app data is disabled.
  Use *Settings → Backup* to create your own backup file.
* You choose when to share. The share dialog can remove GPS location or all sensitive metadata
  from the shared copies.
* Deleted items go to the recycle bin and are permanently removed after the retention period you
  choose or when you empty it. Uninstalling the app deletes the app's private library (copies saved
  to Pictures / Download remain).

## Children

The app is not directed at children and collects no personal data from them.

## Play Console "Data safety" guidance (review before submitting)

* Data collected by the developer: **none** (no data is transmitted to the developer).
* Data shared: location is sent to a geocoding/tile service **only** after the user enables these
  optional features — declare *Approximate/Precise location* as *optional*, processed ephemerally,
  for *App functionality*, if you consider these transfers in scope.
* Google ML Kit: declare according to Google's current ML Kit Data safety guidance (diagnostics /
  performance metrics collected by the SDK).
* Encryption in transit: tile and geocoder requests use HTTPS.
* Users can request deletion: all data is local; deleting items or uninstalling removes it.
