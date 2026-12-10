# Shunno Scan (শূন্য স্ক্যান)

Offline document scanner, multi-script OCR and searchable PDF maker for Android. Platform Views
with an iOS (Cupertino) visual style, no UI framework, no ads, no accounts.

## ⬇️ Download (one click)

### [**Download ShunnoScan.apk**](https://raw.githubusercontent.com/asanaim/ShunnoScan/main/download/ShunnoScan.apk)

Tap the link on an Android phone, open the downloaded file and allow "Install unknown apps" when
asked. No GitHub account needed. Android 7.0+ · 64-bit ARM · 6.7 MB · free · version 3.1.1.
SHA-256 `be312b7e026a2c2213967e9374376262d04e00a8189a583d41a6b6d80b9f75f8`, signed by
CN=Sayed Naim (certificate SHA-256 `b320d63d…bc97c3ab0`).

> If the app ever closes unexpectedly, open it again and tap **Share Report**; send the report via
> [Issues](https://github.com/asanaim/ShunnoScan/issues). Reports stay on the phone unless you share them.
>
> Updating from v2.x: uninstall the old app first (v2 builds were signed with a temporary key).
> Files in `Downloads/ShunnoScan` are kept; the in-app library is not.

## Features

| Feature | Behaviour |
|---|---|
| Camera scan | Google ML Kit document scanner: edge detection, perspective correction, cleanup filters, up to 100 pages, gallery import inside the scanner |
| Gallery import | Up to 50 photos through the system photo picker (EXIF rotation applied) |
| Searchable PDF | Each page is the scanned JPEG with an invisible, exactly positioned Unicode text layer; search, select and copy work in Acrobat, Chrome, Google Drive, Preview |
| OCR on/off | Shows or hides the recognised text on the scan cards (preview, Full OCR, Copy Text, Table CSV, Save Contact). Text is recognised either way, so **every PDF is searchable**, and search covers it. Remembered |
| OCR languages | Built in: **English**, **Bangla + English**. Download on demand (SHA-256 verified): **Devanagari, Chinese, Japanese, Korean** (each + English). Remove from the language sheet or by long-pressing a chip |
| Smart file names | Named after the first heading of page 1, keeping Bangla vowel signs and hasanta (`বাংলাদেশ_কৃষি_ব্যাংক_9445.pdf`) |
| Rename | Every new scan opens a **Name this scan** dialog (Keep or Save Name); any document can be renamed later with **Rename** or by tapping its title. Renames the library PDF and its copies in `Downloads/ShunnoScan` |
| ID card 2-in-1 | Front and back stitched onto one A4 page before OCR |
| Auto-redact PII | Emails, phone numbers, card and ID numbers (ASCII or Bengali digits) are painted black **in the image pixels** and removed from the text layer, `.txt` and `.csv` |
| Table to CSV | Rows and columns rebuilt from word positions; RFC 4180 CSV |
| Business card contact | Detected phone and email prefill the Android contact editor |
| Delete | **Delete** on each card removes the scan, its PDF and, unless you choose Keep Downloads, its copies in `Downloads/ShunnoScan`; frees the storage |
| Library and search | All scans and their full OCR text in a local SQLite database; instant search |
| Exports | PDF, TXT and CSV copies in `Downloads/ShunnoScan` (Android 10+); share sheet for PDF, text and CSV |
| Appearance | Light and dark, edge to edge, phone and tablet widths |

## Technology

| Part | Choice | Why |
|---|---|---|
| Language | Kotlin (AGP 9 built-in), JDK 21 toolchain | Same toolchain as Shunno Browser for Android |
| UI | Platform `android.view` / `android.widget`, built in code | No Compose, Material or AndroidX UI libraries in the app's own code |
| Scanner | `play-services-mlkit-document-scanner` 16.0.0 | Camera, edge detection and cropping run inside Play services; near zero APK cost |
| English OCR | `play-services-mlkit-text-recognition` 19.0.2 (unbundled) with Tesseract fallback | Model lives in Play services instead of the APK (the bundled ML Kit model was 11 MB of native code) |
| Multi-script OCR | Tesseract 5 (`tesseract4android` 4.9.0, single threaded), `tessdata_fast` models | Only offline engine with Bangla, Devanagari, CJK |
| PDF | Own streaming writer (`core/SearchablePdf.kt`) | Embeds the JPEG as is (DCTDecode) and writes text with a glyphless Identity-H font, as Tesseract's PDF renderer does. Android's `PdfDocument` re-encodes images losslessly and needs real glyph fonts for Bangla |
| Storage | `SQLiteOpenHelper` (schema unchanged since v2) | No ORM needed for one table |

Architecture details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Requirements

- Android 7.0 (API 24) or later, 64-bit ARM (`arm64-v8a`).
- Google Play services for the camera scanner and for ML Kit English OCR. Without it, gallery
  import and all Tesseract languages (English included) still work.

## Build

Prerequisites: JDK 21, Android SDK with platform `android-37.2` and build tools 36.0.0
(`ANDROID_HOME` set or `local.properties` with `sdk.dir`), `curl`, `sha256sum`.

```bash
git clone https://github.com/asanaim/ShunnoScan.git
cd ShunnoScan
./scripts/fetch-tessdata.sh          # bundled eng + ben models, checksum verified
./gradlew assembleDebug              # app/build/outputs/apk/debug/app-debug.apk
./gradlew assemblePreview            # shrunk like release, signed with the debug key
./gradlew assembleRelease            # needs a signing key, see docs/DEPLOYMENT.md
```

Install on a connected phone: `adb install -r app/build/outputs/apk/preview/app-preview.apk`.

## Test

```bash
./gradlew lintDebug testDebugUnitTest
```

Unit tests cover PII detection, table reconstruction, file naming and the PDF writer (cross
reference offsets, content stream, and when `qpdf` and `pdftotext` are installed, validation and
Unicode extraction of Bangla, Latin and Chinese). Robolectric tests render the main screen in light
and dark mode (`app/build/screenshots/`), check model installation, the database and the file
provider's path restrictions. Details: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Privacy and security

Scans, OCR text and the library stay on the device; Android backup and device transfer are
disabled for app data. The only network request the app itself makes is a user initiated language
download from a pinned `tessdata_fast` commit, verified by size and SHA-256. Google Play services
(scanner, ML Kit English) is a Google component with its own data practices. See
[docs/SECURITY.md](docs/SECURITY.md) for the threat model and known limitations.

## Known limitations

- No on-device test run in this release cycle: the camera flow, ML Kit, Tesseract on ARM and
  MediaStore exports are verified by code review and compilation only (see CHANGELOG).
- 64-bit ARM only; x86 Chromebooks and 32-bit phones are not supported (remove the ABI filter in
  `app/build.gradle.kts` to add them, about +4 MB).
- PII redaction is pattern based: it can miss identifiers OCR misreads and can redact hyphenated
  dates such as `12-05-2026`.
- Android 7 to 9: copies are not written to Downloads; use Share.
- Rename does not change the title stored inside the PDF's metadata (shown by some viewers).
- Scans made before 3.1.0 did not record their Downloads copies: Rename and Delete act only on the
  library copy; remove old Downloads copies with a file manager.
- Scans made with 3.1.0 and OCR Off have no text layer (that release skipped recognition); scan
  them again to make them searchable.

## Contributing

Issues and pull requests are welcome; see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md). Report
security problems privately through GitHub security advisories.

## License

MIT, see [LICENSE](LICENSE). Third party components: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
