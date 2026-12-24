# MKT Paper Scan handoff

(Called Lens Scan until version 0.2; the repository, the package `com.lensscan.app` and the class names keep the old name, so that updates install over it.)

Android document scanner in the look of Pickbook (`ahmedmelaik/bambook`). The owner writes in Egyptian Arabic; the UI is Modern Standard Arabic first (RTL) with English, each string inline as `tr("عربي","English")`.

## Build
Kotlin 2.0.21, AGP 8.7.3, SDK 35, min 26. Every push to `main` runs the unit tests, builds the release APK, walks through the app on an emulator (`TourTest`, pictures in the `tour` artifact) and only then replaces `MKT-Paper-Scan.apk` on the `latest` release. Raise `versionCode` for each release.

### Signing
Builds are signed with the committed key `keystore/lensscan.jks`, which anyone can read. When the repository secret `SIGNING_KEY` is set, `tests/newkey.sh` moves the app to that private key: the old key vouches for the new one, so phones with Android 9 or later update without losing documents (the emulator walk tries this with a throwaway key). Android 8 stays on the old key. Once a build signed this way is out, the secret must never be lost or removed: without it no update installs.

## Code (`app/src/main/java/com/lensscan/app`)
- `core/`: plain Kotlin with no Android, tested on the JVM. `Finder` (edges, line votes, best four-sided shape, on a 320-point picture), `Warp` (straighten, true proportions, snaps to A4), `Looks` (the filters: divide by the paper's colour, tone curve, sharpen), `Pdf` (JPEG pages put in as they are).
- `data/`: `Store` (documents as one JSON file and pictures in private storage; the photo is kept, so every choice can be changed later), `Photos`, `Export`, `Settings`.
- Text: `Texts` reads pages one by one in the background with Tesseract (`tesseract4android`, Arabic and English "fast" data in `assets/tessdata`, Apache 2.0). Each page is read with both languages at once and with each alone, and `core/Reading` joins the results (the English reading also repairs numbers, which the Arabic one sometimes shortens). The words lie unseen in exported PDFs and are searched from the home screen.
  Do not use the library's `-openmp` variant: its ARM build stopped the app in the middle of reading on the emulator. The reader is native code, so `Texts` notes the page it is working on; a page that stopped the app twice is skipped.
- `Marks` keeps signatures and stamps; a page gets copies (`Page.marks`), drawn when its picture is made. `core/Ink` lifts ink off a photo.
- `PdfIn` opens PDF files with Android's reader and turns pages into pictures. `core/Lock` is the password protection (AES-256, revision 6).
- `ui/`: `Root` (navigation as a list of plain addresses), one file per screen. `theme/` and `components/Soft.kt` come from Pickbook.
- `CameraScreen`: CameraX; `Steady` decides when auto capture fires and never takes the same sheet twice.
- The app has no internet permission.

## Known gaps
Handwriting is not read. PDF files with a password open only on Android 15 or later. Pages of an opened PDF become pictures.
