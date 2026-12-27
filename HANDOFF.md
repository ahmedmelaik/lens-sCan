# Naskh handoff

(Called Lens Scan until version 0.2 and MKT Paper Scan until 0.4; the repository, the package `com.lensscan.app` and the class names keep the old name, so that updates install over it.)

Android document scanner that looks like a copying machine ("The machine", chosen by the owner on 26 December 2026; it replaced the look and the four styles taken from Pickbook). The owner writes in Egyptian Arabic; the UI is Modern Standard Arabic first (RTL) with English, each string inline as `tr("عربي","English")`.

## Build
Kotlin 2.0.21, AGP 8.10.1, SDK 36, min 26. Every push to `main` runs the unit tests and lint, builds the release APK, walks through the app on an emulator (`TourTest`, pictures in the `tour` artifact) and only then replaces `Naskh.apk` on the `latest` release. Raise `versionCode` for each release.

A push to the branch `review` publishes nothing. It runs the checks, the walk on Android 14 and 16, and `tests/bench.sh`, which times this version and the one on `main` with 200 documents on the same machine. Results land on the branches `lint`, `bench`, `walk-34` and `walk-36`. Compare only numbers of one run: the machines differ by a third.

### Signing
Builds are signed with the committed key `keystore/lensscan.jks`, which anyone can read. When the repository secret `SIGNING_KEY` is set, `tests/newkey.sh` moves the app to that private key: the old key vouches for the new one, so phones with Android 9 or later update without losing documents (the emulator walk tries this with a throwaway key). Android 8 stays on the old key. Once a build signed this way is out, the secret must never be lost or removed: without it no update installs.

## Code (`app/src/main/java/com/lensscan/app`)
- `core/`: plain Kotlin with no Android, tested on the JVM. `Finder` (edges, line votes, best four-sided shape, on a 320-point picture), `Warp` (straighten, true proportions, snaps to A4), `Looks` (the filters: divide by the paper's colour, tone curve, sharpen), `Pdf` (JPEG pages put in as they are).
- `data/`: `Store` (documents as one JSON file and pictures in private storage; the photo is kept, so every choice can be changed later), `Photos`, `Export`, `Settings`.
- Text: `Texts` reads pages one by one in the background with Tesseract (`tesseract4android`, Arabic and English "fast" data in `assets/tessdata`, Apache 2.0). Each page is read with both languages at once and with each alone, and `core/Reading` joins the results (the English reading also repairs numbers, which the Arabic one sometimes shortens). The words lie unseen in exported PDFs and are searched from the home screen.
  Do not use the library's `-openmp` variant: its ARM build stopped the app in the middle of reading on the emulator. The reader is native code, so `Texts` notes the page it is working on; a page that stopped the app twice is skipped.
- `Marks` keeps signatures and stamps; a page gets copies (`Page.marks`), drawn when its picture is made. `core/Ink` lifts ink off a photo.
- `PdfIn` opens PDF files with Android's reader and turns pages into pictures. `core/Lock` is the password protection (AES-256, revision 6).
- Cleaning extras: `core/Shade` removes what a hard-edged shadow leaves (soft borders are shadow, sharp ones print), `core/Hands` paints over skin-coloured shapes that come in from an edge (`Page.hands`, off for cards because of the portrait).
- Books: `core/Book` finds the fold, gives two quads over the same photo, and straightens bent lines by comparing narrow upright strips (`Page.bend`).
- Writing: `core/Trace` lines and boxes are kept with the page (`Page.traces`) and drawn when its picture is made. Words under a hiding box or the eraser are left out of search, copied text, PDF and Word by `Texts.of`; never use the raw words. Cropping moves the boxes along (`Page.cropped`).
- Speed: the main thread only changes lists in memory. `Store.save` and `Store.load` work in the background (`Store.ready` lets the screens in), `PageText.words` come from the disk when asked for, so never call them in composition. `Store.thumb` is the small copy for lists. `Store.flat` keeps the sheet cut out last, because its words and other filters start from it.
- `Store.failed`: pages that could not be made even at a smaller size; `Root` tells the user and offers to try again.
- `Page.wish` names the newer choices only where they are used, so an update does not make every old page again.
- `Folders`: a lock keeps documents out of the list, search and screenshots until the phone's own lock is passed (`ui/Gate`); files are not encrypted. Open folders close after a minute away.
- Names: `core/Titles` picks a heading, subject line, kind of paper or sender from the words. While `Doc.plain` (the date name) is there, `Texts.name` renames the document after its text; a name the user gives empties `plain`.
- `Store.merge` and `Store.part` move pages between documents, or copy them with files of their own; both return an undo.
- `core/Vault` closes a backup with a password (`.naskh`: PBKDF2-SHA256, 600,000 rounds, then AES-256-GCM in numbered blocks). People keep these files, so never change the format without a new mark at the start.
- `Backup`: one zip with photos, words, lists and signatures; finished pictures are made again on restoring. Documents already there are left alone.
- `ExportSheet` shares chosen pages as a PDF or as pictures (one for each page, or joined: under one another, or a card's two sides on an A4 sheet) and saves pictures to the gallery (`Export.gallery`).
- PDF tools: `data/Desk` holds working copies of files in the cache and runs one `Tool` after the other (`ui/ToolsScreen`). `data/PdfEdit` is the only place that uses the PDF library (`pdfbox-android`, set up in `LensScanApp`): merging, arranging, locking and compressing keep the pages as they are. `core/Glyphs` turns the letters it finds in a file into words, with Arabic in reading order also when it is stored mirrored, as our own files do. `core/Office` writes Excel (columns guessed from the gaps between words, `Grid`) and PowerPoint (each page a picture).
- Changing print: `ui/EditScreen` covers the old words with a box in the paper's colour (`Tip.PATCH`) and lays the new text on it as a mark with `Mark.text` (`data/Typed`); `Texts.of` gives the changed text.
- Computer screens: `core/Screen` (`Look.SCREEN`) takes out moiré, tint and uneven light. Such pages skip `Hands` and `Shade`.
- `core/Docx` writes the Word file; `Photos.watermark` is applied only to exported copies.
- `ui/`: `Root` (navigation as a list of plain addresses), one file per screen. The look: `theme/Theme.kt` holds the colours (`Tint`, day and night) and the one font (Alexandria, two weights, sizes 28/18/15/13); `components/Keys.kt` the glass, the panel and the keys that go down; `components/Parts.kt` rows, fields and page pictures. Every screen has the black glass at the top (`TopRow` or `Glass`), so the status bar icons are always light, and its keys in a `Panel` at the bottom. Messages (`Notes`) show on the display under the top row. `ExportScreen` ends in "خرجت النسخة"; `PageScreen.Reveal` lays the photo over the finished page.
- `CameraScreen`: CameraX; `Shot` is its mode (document, book, card, computer screen, text: the last goes straight to the page's words); `Steady` decides when auto capture fires and never takes the same sheet twice.
- The app has no internet permission.

## Known gaps
Handwriting is not read. Tables do not go to Word. Pages of an opened PDF become pictures once they are edited or signed; the other tools leave them alone. A password that mixes Arabic with Latin letters or digits is refused by the PDF library when opening. The screen filter was made with simulated photos only. A finger lying over print hides that print for good.
