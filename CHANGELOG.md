# Changelog

## 3.1.1 (2026-12-11)

### Changed
- **OCR On/Off now only shows or hides the recognised text** on the scan cards (preview, Full OCR,
  Copy Text, Table CSV, Save Contact). Text is always recognised, so every PDF is searchable and
  library search covers it. 3.1.0 had made OCR Off skip recognition (image only PDFs); that was
  not the intended behaviour. Auto Redact works regardless of the switch again.

### Added
- **Delete** on each card, with confirmation: removes the scan's PDF folder from app storage, its
  library entry and, unless "Keep Downloads" is chosen, its copies in Downloads/ShunnoScan. The
  freed size is shown. Also clears entries whose PDF is already missing.

## 3.1.0 (2026-12-11)

### Added
- **OCR On/Off** chip. Off: pages are saved as an image only PDF without text recognition (much
  faster; no TXT or CSV). Auto Redact needs OCR and is disabled while it is off. The choice is
  remembered between launches.
- **Rename.** Each new scan opens a "Name this scan" dialog with the automatic name (Keep or Save
  Name). Any saved document can be renamed with the new Rename button or by tapping its title.
  The library PDF and its Downloads/ShunnoScan copies (PDF, TXT, CSV) are renamed together; names
  keep any language and spaces, characters file systems reject become "_".

### Changed
- Library database version 2: one added column recording each scan's Downloads copies. Existing
  libraries upgrade in place. Scans made before 3.1.0 rename only their library copy.
- Cards show "Image PDF" for scans without text; the action row (Rename first) is always shown.

## 3.0.3 (2026-11-28)

### Fixed
- Camera Scan failed with "Scanner unavailable: NullPointerException" on a device. ML Kit looks up
  its internal services by class at runtime; R8 had merged and removed classes in that code. ML
  Kit, Firebase components and Play services' ML Kit internals are now kept unchanged by R8
  (+0.2 MB). The unshrunk chain (Camera Scan, ML Kit delegate, Play services scanner request) is
  covered by a test with simulated Play services.

### Changed
- An unexpected scanner failure opens a dialog with the error, an Import Gallery shortcut and
  Share Details (full stack trace) instead of a short toast.

## 3.0.2 (2026-11-28)

### Fixed
- Crash on tapping Camera Scan: creating the ML Kit scanner client throws (for example
  `IllegalStateException: MlKitContext has not been initialized`) instead of failing its task, and
  that call was unguarded on the main thread. It is now guarded, and ML Kit is also initialised at
  app start. Phones the scanner rejects (no Play services, under about 1.7 GB RAM) get a message
  pointing to Import Gallery.
- Crash report dialog did not appear after a crash: Android restores the screen with saved state,
  and the check ran only without it. The report is now offered on every launch until shared or
  dismissed.
- Concurrent first run copies of the bundled OCR models could collide; the copy is now serialised.

### Changed
- App icon and header logo: the Shunno ring inside scanner viewfinder corners.

## 3.0.1 (2026-11-27)

Stability release after a crash report from a device (no log available).

### Added
- Local crash recorder: Java and Kotlin crashes are written to app storage; native crashes, ANRs
  and low memory kills are read from the system on Android 11 and later. On the next launch the
  app offers to share the report. Nothing is sent automatically.

### Changed
- Tesseract switched from the OpenMP build to the single threaded build: fewer native threads
  and lower peak memory during OCR.
- Page decode cap lowered from 3000 px to 2480 px (A4 at 300 dpi): about 32 % less memory per page.

### Fixed
- An `Error` (for example a native `LinkageError`) on the scan thread stopped the whole app; it now
  fails only that scan with a message.

## 3.0.0 (2026-11-27)

Rewrite for size, speed of startup and correctness. All v2.1 features kept.

### Changed
- UI rebuilt with platform Views (no Jetpack Compose, Material 3, AndroidX UI or coroutines);
  light and dark appearance, edge to edge.
- English OCR uses the unbundled ML Kit model from Play services, with bundled Tesseract English
  as an automatic offline fallback.
- Own searchable PDF writer: page JPEGs embedded without re-encoding, Unicode text layer through a
  glyphless font (exact copy and search for Bangla and CJK), A4 sized pages.
- Pages are decoded (≤ 3000 px), recognised and written one at a time.
- Native libraries packaged compressed; library strings limited to English and Bangla.
- App icon: the Shunno Browser mark on a mint to emerald gradient.
- Release APK 6.7 MB (v2.1 debug APK as uploaded: 33 MB).

### Fixed
- Auto-redact painted a vector box over an intact image (recoverable) and left PII in the CSV;
  now pixels are blacked out and CSV, TXT and PDF text are redacted.
- Card and phone numbers split across OCR words (for example `4111 1111 1111 1111`) and Bengali
  digits were not detected.
- Gallery photos were decoded at full resolution all at once (out of memory on large imports) and
  ignored EXIF rotation on Android 7 to 8.
- PDFs lived in the cache directory and could disappear; now in app storage.
- Language downloads had no integrity check; now pinned commit, size and SHA-256.
- Invisible download URL text on every page polluted search and copy; moved to document info.
- App data was included in Android cloud backup.
- Adaptive icon had no fallback for Android 7.x.

### Build
- AGP 9.5.2, Gradle 9.9.2 wrapper, JDK 21, compile SDK 37.2, target SDK 36.
- CI on Node 24 action releases pinned by commit; lint, unit, PDF and Robolectric UI tests;
  8 MB APK budget. Publishing is a separate manual workflow that requires a release key.
- Removed `tools/patch_original_lens_apk.ps1` and the duplicate `com.vellumscan` sources.

### Not verified
- No run on a physical device or emulator: camera scanner, ML Kit, Tesseract on ARM, MediaStore
  exports and share intents are verified by compilation, lint and review only.
