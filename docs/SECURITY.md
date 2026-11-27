# Security and privacy

## Reporting a vulnerability

Use GitHub private vulnerability reporting:
<https://github.com/asanaim/ShunnoScan/security/advisories/new>. Do not open public issues for
security problems and do not attach real identity documents.

## Assets and threat model

| Asset | Threat | Control |
|---|---|---|
| Scanned images, OCR text, library | Leak through backup, other apps, cloud | Private app storage; `allowBackup=false`, data extraction rules exclude everything; provider not exported |
| Shared PDFs | Other apps reading more than the chosen file | `PdfProvider` is read only, serves only `files/pdfs` and legacy `cache` roots, canonical path check rejects `../`, grants are per share intent |
| Redacted documents | Recovering redacted values | Black bars are painted into the image pixels before JPEG encoding; redacted words are removed from the PDF text layer, `.txt` and `.csv` (v2 drew a vector rectangle over an intact image and left the CSV unredacted) |
| Downloaded OCR models | Tampered or truncated model | HTTPS only (cleartext disabled, system CAs only), pinned `tessdata_fast` commit, redirects not followed, exact size and SHA-256 checked before an atomic rename |
| Bundled models | Supply chain at build time | `scripts/fetch-tessdata.sh` verifies SHA-256; the build fails when models are missing |
| Build pipeline | Moved action tags, leaked keys | Actions pinned to commits; release workflow is manual and decodes the keystore only into the runner temp directory |

## Network

The app requests `INTERNET` only for the optional language downloads it starts on the user's
request. It sends no analytics of its own and has no accounts.

**Google Play services is outside this boundary.** The camera scanner and ML Kit English OCR run
inside Google Play services. Images are processed on the device, but Play services downloads the
models and ML Kit libraries may send usage and diagnostic logs to Google under Google's terms.
Users who want no Google component can use Import Gallery with Bangla + English or any Tesseract
language (English through Tesseract is used automatically when ML Kit is unavailable).

## Permissions

| Permission | Purpose |
|---|---|
| `INTERNET` | Optional language model downloads |
| `ACCESS_NETWORK_STATE` | Merged from Play services / ML Kit libraries |
| `<package>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX internal, signature level, merged from libraries |

The app's own manifest declares only `INTERNET`. No camera, storage or contacts permission is requested: the scanner runs in Play services, gallery
access uses the system picker, Downloads copies use MediaStore, and contacts open the system editor.

## Known limitations

- PII detection is pattern based. It finds emails, 8 to 19 digit numbers (optionally hyphenated,
  ASCII or Bengali digits) and spaced groups with 10 to 19 digits that start with `+` or `0` or are
  all 4-digit groups. It misses identifiers the OCR misreads, names, addresses and numbers in other
  formats, and it redacts some non-sensitive values such as hyphenated dates. Review redacted
  output before sharing.
- Files in `Downloads/ShunnoScan` are public storage readable by apps with media access.
- The library database is not encrypted beyond Android's file based encryption.
- Android 7 to 9 use the platform `ExifInterface`, which has known parsing defects in old releases.
- No security review by a third party has been performed.
