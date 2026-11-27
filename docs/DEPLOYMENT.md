# Deployment

## Signing key (once)

Android installs an update only if it is signed with the same key as the installed app. Create one
key and keep it backed up outside the repository:

```bash
./scripts/make-keystore.sh ~/.android-keys/shunno-scan-release.jks
cp keystore.properties.example keystore.properties   # fill in, never commit
./gradlew assembleRelease
scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk
```

Without a key, `assembleRelease` produces `app-release-unsigned.apk`, which cannot be installed.
Use `assemblePreview` for testing.

Note: v2.x release APKs were built by CI with a throwaway debug key, so phones that installed
them must uninstall once before installing a v3 APK signed with the new key. Copy anything needed
out of `Downloads/ShunnoScan` first (those files stay); the in-app library is removed with the app.

## GitHub release (1-click download link)

1. Repository Settings → Secrets and variables → Actions, add:
   - `SHUNNO_KEYSTORE_BASE64`: output of `base64 -w0 ~/.android-keys/shunno-scan-release.jks`
   - `SHUNNO_KEYSTORE_PASSWORD`, `SHUNNO_KEY_ALIAS` (`shunnoscan`), `SHUNNO_KEY_PASSWORD`
2. Actions → Release → Run workflow.

The workflow runs the tests, builds and verifies the signed APK and replaces the `latest` release
with `ShunnoScan.apk`, so this link always serves the newest build:
`https://github.com/asanaim/ShunnoScan/releases/latest/download/ShunnoScan.apk`

The README and landing page link to a copy committed in the repository instead,
`download/ShunnoScan.apk`, served at
`https://raw.githubusercontent.com/asanaim/ShunnoScan/main/download/ShunnoScan.apk`. To update it, build the
signed release, copy `app/build/outputs/apk/release/app-release.apk` to `download/ShunnoScan.apk`,
update the version, size and SHA-256 in the README, save
`app/build/outputs/mapping/release/mapping.txt` gzipped as `download/mapping/ShunnoScan-<version>-mapping.txt.gz`
(needed to decode stack traces from users: `retrace mapping.txt trace.txt`), and push. Keep exactly one APK in `download/`:
each pushed APK stays in Git history permanently.

The release workflow never runs on push. CI (`ci.yml`) builds and tests every push and pull request and uploads
unsigned and preview APKs as workflow artifacts only.

## Landing page

`docs/index.html` is a static download page. Enable it under Settings → Pages → Deploy from a
branch → `main` / `docs`. It is served at `https://asanaim.github.io/ShunnoScan/`.

## Versioning

Raise `versionCode` and `versionName` in `app/build.gradle.kts` and add a `CHANGELOG.md` entry for
every release.
