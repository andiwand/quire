# Quire — plan

Open Scanner: a document scanner for iPhone and Android that keeps nothing to itself. Paper in,
a searchable PDF out, saved where the user chooses. Rules and layout: [AGENTS.md](AGENTS.md).

## Goal

- **Scan:** the camera finds the page (live edges, taken by itself when steady, or by a tap),
  straightens it, and cleans it up (colour, greyscale, black and white; shadows and the
  background removed). Corners can be moved by hand.
- **Import:** photos already on the phone (through the system photo picker, or shared to the app)
  are found, straightened, cleaned and read the same way as a scan, and can be mixed with
  camera pages in one document. A photo with no page found is kept whole.
- **Document:** several pages into one PDF; pages added, reordered, rotated, retaken, removed.
- **Text:** OCR on the phone, written into the PDF as an invisible text layer, so it is searched
  and its text can be copied wherever it ends up.
- **Name:** by date and what it says (`2026-12-21 Brightline Energy Invoice.pdf`), from the text on
  the phone; the user can change it before saving.
- **Save:** on the phone (iOS Files, an Android folder the user picks), the share sheet, or a
  WebDAV folder: Nextcloud, ownCloud, a NAS or any other WebDAV server (with an app password).
  Uploads wait in a queue while offline and are retried; a scan is kept until its upload is done.
- **Standalone:** no account, no telemetry, nothing sent anywhere else.

## Borders

- Not a document manager: finding, tagging and filing documents is the job of where they are
  saved (Nextcloud, Paperless, a folder).
- No cloud OCR, no sync of our own, no server of ours.

## Platforms

- **iOS** (Swift, SwiftUI, iOS 17+): VisionKit's document camera finds, straightens and cleans
  pages; Vision reads the text; PDFKit writes the PDF. Most of the scanning comes with the system.
- **Android** (Kotlin, Compose): the open way, so the app can be on F-Droid and on phones
  without Google Play services: CameraX for the camera, OpenCV for the page, the straightening and
  the looks, Tesseract (tessdata_fast, English and German, downloaded at build time) for the text,
  our own small PDF writer, OkHttp for WebDAV, WorkManager for the upload queue.
- No PWA: the camera, edge detection and OCR in a browser are too weak, and a scanner should
  not need a server to load its code from.

## Next

1. **Scaffolding** (done): the repository, empty apps that build on both platforms, CI.

Steps 2 to 6 are done in a first version on both platforms (December 2026); the shared rules are
in `spec/`. What is left of them: a share extension on iOS (photos shared to the app), tested
auto-capture on an Android phone, self-signed certificates for a NAS.

2. **Capture:** one page found, straightened, cleaned, the corners adjustable; iOS through
   VisionKit, Android through the chosen engine.
3. **Documents:** several pages, the page editor, filters, the PDF written, saved on the phone
   and through the share sheet.
4. **Text:** OCR into the PDF's text layer; the languages to read chosen in the settings
   (German and English first).
5. **Places to save:** WebDAV folders (address, user, app password, folder; checked once when
   added), presets for Nextcloud and ownCloud, the upload queue.
6. **Names:** date and words from the text, a pattern the user can change.
7. **Release:** App Store, Google Play, F-Droid. Done: the website (`website/`, GitHub Pages),
   the store texts and the screenshots (`screenshots/`, fastlane in each app). Left: signing,
   the release workflows, the store entries, the F-Droid metadata.

## Later

Next, one after the other (from the audit of December 2026): small files (B&W as 1-bit CCITT G4,
a quality setting, the size in the save sheet); a blur check (and the sharpest frame on Android);
an automatic look per page; ID cards (both sides on one page); books (a spread split at the
spine); PDFs already on the phone; a "Scanned" look (the page made to look as if it came out of a
scanner: a slight tilt, paper grain and toner, also for imported PDFs); a fast path (save to the
last place without asking, a widget, Shortcuts, a Quick Settings tile); PDF/A and a password;
more languages for the text.

- PDFs already on the phone, cleaned up and read the same way.
- Receipts, ID cards (both sides on one page), books (two pages at once).
- A PDF/A option for archives.

## Open questions

- **OCR on iOS:** Vision is built in and good; is a second open engine needed for the same
  results on both platforms, or is "the best each system has" fine?
- **PDF:** plain PDF 1.7 or PDF/A-2b by default; how much compression (JPEG quality, black and
  white as JBIG2 or CCITT G4) for small files that still read well.
- **Releasing:** tags per platform; fastlane as in almucantar or by hand.
