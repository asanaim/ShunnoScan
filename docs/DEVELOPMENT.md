# Development

## Setup

1. JDK 21 (Gradle toolchain), Android SDK: `platforms;android-37.2`, `build-tools;36.0.0`.
2. `./scripts/fetch-tessdata.sh` (needed once; models are git ignored).
3. Open in Android Studio or use the Gradle wrapper (Gradle 9.9.2, checksum pinned).

Optional for the full PDF test: `qpdf` and `poppler-utils` (`pdftotext`) on `PATH`; without them
that one test is skipped.

## Commands

| Task | Command |
|---|---|
| Lint (aborts on errors) | `./gradlew lintDebug` |
| All JVM tests | `./gradlew testDebugUnitTest` |
| Debug APK | `./gradlew assembleDebug` |
| Shrunk APK signed with debug key | `./gradlew assemblePreview` |
| Release APK | `./gradlew assembleRelease` |
| Inspect an APK | `scripts/verify-apk.sh path/to.apk` |
| Rebuild the glyphless font | `python3 scripts/make_glyphless_font.py app/src/main/assets/glyphless.ttf` |

Robolectric screenshots of the main screen land in `app/build/screenshots/`.

## Conventions

- Logic that does not need Android goes in `core/` and gets a JVM unit test.
- No new runtime dependencies without a measured reason; check the release APK size (CI budget
  8 MB) and `scripts/verify-apk.sh` output.
- UI: platform Views via `Ui.kt` helpers; colors only from `res/values*/colors.xml` (light and
  dark); text sizes from the iOS ramp.
- Main thread owns `ScanEngine` state; OCR only on the scan worker.
- Keep the database schema and `applicationId` stable; existing users upgrade in place.
- Kotlin official style, 4 space indent, LF line endings (`.editorconfig`).

## Pull requests

Run `./gradlew lintDebug testDebugUnitTest assembleRelease`, update `CHANGELOG.md`, and state in
the PR what was and was not tested on a device.
