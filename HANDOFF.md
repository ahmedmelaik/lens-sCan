# Lens Scan handoff

Android document scanner in the look of Pickbook (`ahmedmelaik/bambook`). The owner writes in Egyptian Arabic; the UI is Modern Standard Arabic first (RTL) with English, each string inline as `tr("عربي","English")`.

## Build
Kotlin 2.0.21, AGP 8.7.3, SDK 35, min 26. Every push to `main` runs the unit tests, builds the release APK, walks through the app on an emulator (`TourTest`, pictures in the `tour` artifact) and only then replaces `LensScan.apk` on the `latest` release. Signed with the committed key `keystore/lensscan.jks`; raise `versionCode` for each release.

## Code (`app/src/main/java/com/lensscan/app`)
- `core/`: plain Kotlin with no Android, tested on the JVM. `Finder` (edges, line votes, best four-sided shape, on a 320-point picture), `Warp` (straighten, true proportions, snaps to A4), `Looks` (the filters: divide by the paper's colour, tone curve, sharpen), `Pdf` (JPEG pages put in as they are).
- `data/`: `Store` (documents as one JSON file and pictures in private storage; the photo is kept, so every choice can be changed later), `Photos`, `Export`, `Settings`.
- `ui/`: `Root` (navigation as a list of plain addresses), one file per screen. `theme/` and `components/Soft.kt` come from Pickbook.
- `CameraScreen`: CameraX; `Steady` decides when auto capture fires and never takes the same sheet twice.
- The app has no internet permission.

## Known gaps
No text recognition (ML Kit does not read Arabic), no PDF import, no passwords.
